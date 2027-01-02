package org.jarvis.ans100.alpha.data

/**
 * Owns the trainable text decoder, its durable snapshot and the trusted-feedback
 * gate. Candidate models are committed only after their snapshot is saved, so a
 * storage failure never replaces the last durable in-memory model.
 */
class ANS100TrainableLanguageModule(
    private val storage: ANS100SequenceModelStorage,
    private val feedbackTrainer: ANS100SequenceFeedbackTrainer = ANS100SequenceFeedbackTrainer(),
) {
    data class Status(
        val trained: Boolean,
        val vocabularySize: Int,
        val hiddenSize: Int,
        val storageLoaded: Boolean,
        val storageError: String?,
    )

    private var decoder = newDecoder()
    private var conceptAssociations = ANS100ConceptAssociationLearner()
    private var conceptRelations = ANS100ConceptRelationLearner()
    private var spikeTokenReadout = ANS100SpikeTokenReadout()
    private var storageLoaded = false
    private var storageError: String? = null
    private var requiresOpenVocabularyUpgrade = false

    init {
        try {
            val snapshot = storage.readSnapshot()
            if (snapshot != null) {
                val parts = snapshot.split(MODULE_SNAPSHOT_SEPARATOR, limit = 5)
                val legacySnapshot = parts.size == 4 && parts[0] == LEGACY_MODULE_SNAPSHOT_MAGIC
                require(legacySnapshot || (parts.size == 5 && parts[0] == MODULE_SNAPSHOT_MAGIC)) {
                    "Unsupported module snapshot version; reset or re-import using the current format"
                }
                val candidate = newDecoder()
                if (parts[1].isNotBlank()) candidate.restoreSnapshot(parts[1])
                val associations = ANS100ConceptAssociationLearner().also { it.restoreSnapshot(parts[2]) }
                val relations = ANS100ConceptRelationLearner().also { it.restoreSnapshot(parts[3]) }
                val spikeReadout = ANS100SpikeTokenReadout().also { if (parts.size == 5) it.restoreSnapshot(parts[4]) }
                decoder = candidate
                conceptAssociations = associations
                conceptRelations = relations
                spikeTokenReadout = spikeReadout
                storageLoaded = true
                requiresOpenVocabularyUpgrade = candidate.requiresOpenVocabularyUpgrade
            }
        } catch (error: Exception) {
            storageError = error.message ?: "Не удалось восстановить нейронную языковую модель."
        }
    }

    @Synchronized
    fun train(
        examples: List<String>,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
        learningRate: Double = ANS100TrainableSequenceDecoder.DEFAULT_LEARNING_RATE,
    ): ANS100TrainableSequenceDecoder.TrainingReport {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = newDecoder()
        val report = candidate.train(examples, epochs, learningRate)
        val associations = trainAssociations(examples)
        persistCandidate(candidate, associations)
        decoder = candidate
        conceptAssociations = associations
        storageLoaded = true
        storageError = null
        requiresOpenVocabularyUpgrade = false
        return report
    }

    @Synchronized
    fun trainPairs(
        examples: List<Pair<String, String>>,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
        learningRate: Double = ANS100TrainableSequenceDecoder.DEFAULT_LEARNING_RATE,
    ): ANS100TrainableSequenceDecoder.TrainingReport {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = newDecoder()
        val report = candidate.trainPairs(examples, epochs, learningRate)
        val associations = trainAssociations(examples.map { (prompt, answer) -> "$prompt $answer" })
        val relations = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val observedRelations = extractTrainingPairRelations(examples)
        if (observedRelations.isNotEmpty()) relations.add(observedRelations)
        persistCandidate(candidate, associations, relations)
        decoder = candidate
        conceptAssociations = associations
        conceptRelations = relations
        storageLoaded = true
        storageError = null
        requiresOpenVocabularyUpgrade = false
        return report
    }


    /**
     * Trains a fresh candidate on real multi-turn examples and persists it
     * atomically. The context/prompt boundary matches generateWithContext.
     */
    @Synchronized
    fun trainDialoguePairs(
        examples: List<ANS100TrainableSequenceDecoder.DialogueTrainingExample>,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
        learningRate: Double = ANS100TrainableSequenceDecoder.DEFAULT_LEARNING_RATE,
    ): ANS100TrainableSequenceDecoder.TrainingReport {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = newDecoder()
        val report = candidate.trainDialoguePairs(examples, epochs, learningRate)
        val associations = trainAssociations(examples.map { example ->
            listOf(example.context, example.prompt, example.answer).filter { it.isNotBlank() }.joinToString(" ")
        })
        persistCandidate(candidate, associations)
        decoder = candidate
        conceptAssociations = associations
        storageLoaded = true
        storageError = null
        requiresOpenVocabularyUpgrade = false
        return report
    }


    data class HeldOutTrainingReport(
        val training: ANS100TrainableSequenceDecoder.TrainingReport,
        val trainingExampleCount: Int,
        val heldOutExampleCount: Int,
        val exactMatchCount: Int,
        val meanTokenOverlap: Double,
    ) {
        val exactMatchRate: Double
            get() = if (heldOutExampleCount == 0) 0.0 else exactMatchCount.toDouble() / heldOutExampleCount
    }

    /**
     * Deterministically reserves whole prompt groups for validation. A prompt
     * and all of its answers stay on one side, preventing prompt leakage.
     * Held-out answers are never used for gradient updates.
     */
    @Synchronized
    fun trainPairsWithHeldOutValidation(
        examples: List<Pair<String, String>>,
        validationFraction: Double = DEFAULT_VALIDATION_FRACTION,
        splitSeed: Int = DEFAULT_VALIDATION_SEED,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
        learningRate: Double = ANS100TrainableSequenceDecoder.DEFAULT_LEARNING_RATE,
    ): HeldOutTrainingReport {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        require(examples.size >= MIN_VALIDATION_EXAMPLES)
        require(validationFraction in MIN_VALIDATION_FRACTION..MAX_VALIDATION_FRACTION)
        require(examples.all { (prompt, answer) ->
            prompt.isNotBlank() && answer.isNotBlank()
        })

        fun normalizePrompt(value: String): String = value.lowercase(java.util.Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("\\s+"), " ")
            .trim()

        val groups = examples.groupBy { normalizePrompt(it.first) }.entries
        require(groups.size >= MIN_VALIDATION_PROMPT_GROUPS) {
            "held-out validation requires at least three distinct prompts"
        }
        val heldOutGroupCount = (groups.size * validationFraction).toInt()
            .coerceIn(1, groups.size - 1)
        val heldOutKeys = groups.map { it.key }.shuffled(kotlin.random.Random(splitSeed))
            .take(heldOutGroupCount).toSet()
        val training = examples.filterNot { normalizePrompt(it.first) in heldOutKeys }
        val heldOut = examples.filter { normalizePrompt(it.first) in heldOutKeys }
        check(training.isNotEmpty() && heldOut.isNotEmpty())

        val candidate = newDecoder()
        val trainingReport = candidate.trainPairs(training, epochs, learningRate)
        val associations = trainAssociations(training.flatMap { listOf(it.first, it.second) })
        var exactMatches = 0
        var overlapTotal = 0.0
        heldOut.forEach { (prompt, expected) ->
            val generated = candidate.generate(prompt).text
            val actualTokens = validationTokens(generated)
            val expectedTokens = validationTokens(expected)
            if (normalizeValidationText(generated) == normalizeValidationText(expected)) {
                exactMatches += 1
            }
            val common = actualTokens.groupingBy { it }.eachCount().let { actualCounts ->
                expectedTokens.groupingBy { it }.eachCount().entries.sumOf { (token, count) ->
                    minOf(count, actualCounts[token] ?: 0)
                }
            }
            val denominator = actualTokens.size + expectedTokens.size
            overlapTotal += if (denominator == 0) 0.0 else 2.0 * common / denominator
        }
        persistCandidate(candidate, associations)
        decoder = candidate
        conceptAssociations = associations
        storageLoaded = true
        storageError = null
        requiresOpenVocabularyUpgrade = false
        return HeldOutTrainingReport(
            training = trainingReport,
            trainingExampleCount = training.size,
            heldOutExampleCount = heldOut.size,
            exactMatchCount = exactMatches,
            meanTokenOverlap = overlapTotal / heldOut.size,
        )
    }

    /**
     * Splits complete prompt groups before training, then learns the retained
     * multi-turn examples with the same context/prompt order used at inference.
     */
    @Synchronized
    fun trainDialoguePairsWithHeldOutValidation(
        examples: List<ANS100TrainableSequenceDecoder.DialogueTrainingExample>,
        validationFraction: Double = DEFAULT_VALIDATION_FRACTION,
        splitSeed: Int = DEFAULT_VALIDATION_SEED,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
        learningRate: Double = ANS100TrainableSequenceDecoder.DEFAULT_LEARNING_RATE,
    ): HeldOutTrainingReport {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        require(examples.size >= MIN_VALIDATION_EXAMPLES)
        // Prompt groups use the current user turn, not its preceding context, so
        // repeated questions with different history cannot leak across partitions.
        val groups = examples.groupBy { normalizePromptForSplit(it.prompt) }.entries
        require(groups.size >= MIN_VALIDATION_PROMPT_GROUPS) {
            "held-out dialogue validation requires at least three distinct current prompts"
        }
        require(validationFraction in MIN_VALIDATION_FRACTION..MAX_VALIDATION_FRACTION)
        val heldOutGroupCount = (groups.size * validationFraction).toInt()
            .coerceIn(1, groups.size - 1)
        val heldOutKeys = groups.map { it.key }.shuffled(kotlin.random.Random(splitSeed))
            .take(heldOutGroupCount).toSet()
        val trainingExamples = examples.filterNot { normalizePromptForSplit(it.prompt) in heldOutKeys }
        val heldOutExamples = examples.filter { normalizePromptForSplit(it.prompt) in heldOutKeys }
        check(trainingExamples.isNotEmpty() && heldOutExamples.isNotEmpty())

        val candidate = newDecoder()
        val trainingReport = candidate.trainDialoguePairs(trainingExamples, epochs, learningRate)
        val associations = trainAssociations(trainingExamples.flatMap { listOf(it.context, it.prompt, it.answer) }.filter { it.isNotBlank() })
        var exactMatches = 0
        var overlapTotal = 0.0
        heldOutExamples.forEach { example ->
            val generated = candidate.generateWithContext(example.prompt, example.context).text
            val actualTokens = validationTokens(generated)
            val expectedTokens = validationTokens(example.answer)
            if (normalizeValidationText(generated) == normalizeValidationText(example.answer)) {
                exactMatches += 1
            }
            val actualCounts = actualTokens.groupingBy { it }.eachCount()
            val common = expectedTokens.groupingBy { it }.eachCount().entries.sumOf { (token, count) ->
                minOf(count, actualCounts[token] ?: 0)
            }
            val denominator = actualTokens.size + expectedTokens.size
            overlapTotal += if (denominator == 0) 0.0 else 2.0 * common / denominator
        }
        persistCandidate(candidate, associations)
        decoder = candidate
        conceptAssociations = associations
        storageLoaded = true
        storageError = null
        requiresOpenVocabularyUpgrade = false
        return HeldOutTrainingReport(
            training = trainingReport,
            trainingExampleCount = trainingExamples.size,
            heldOutExampleCount = heldOutExamples.size,
            exactMatchCount = exactMatches,
            meanTokenOverlap = overlapTotal / heldOutExamples.size,
        )
    }

    private fun normalizePromptForSplit(value: String): String =
        value.lowercase(java.util.Locale.ROOT).replace('ё', 'е')
            .replace(Regex("\\s+"), " ").trim()

    private fun normalizeValidationText(value: String): String =
        value.lowercase(java.util.Locale.ROOT).replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun validationTokens(value: String): List<String> =
        normalizeValidationText(value).split(Regex("\\s+")).filter { it.isNotBlank() }

    /**
     * Replaces explicitly supplied subject-relation-object knowledge and persists it
     * alongside the current decoder. No relations are inferred from word co-occurrence.
     */
    @Synchronized
    fun trainConceptRelations(
        examples: List<ANS100ConceptRelationLearner.RelationExample>,
    ): Int {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val previousCount = candidate.relationCount
        candidate.add(examples)
        val count = candidate.relationCount - previousCount
        persistCandidate(decoder, conceptAssociations, candidate)
        conceptRelations = candidate
        storageLoaded = true
        return count
    }

    /** Adds explicit triples without discarding previously learned relations. */
    @Synchronized
    /** Adds explicit triples without discarding previously learned relations. */
    fun addConceptRelations(
        examples: List<ANS100ConceptRelationLearner.RelationExample>,
    ): Int {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val count = candidate.add(examples)
        persistCandidate(decoder, conceptAssociations, candidate)
        conceptRelations = candidate
        storageLoaded = true
        return count
    }

    /**
     * Extracts relation candidates from ordinary sentences using only relation
     * phrases already learned from explicit triples. Conflicts are reported and
     * excluded; accepted additions are persisted before becoming active.
     */
    @Synchronized
    fun learnConceptRelationsFromText(
        text: String,
        exclusiveRelations: Set<String> = emptySet(),
    ): ANS100ConceptRelationLearner.ExtractionReport {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val report = candidate.learnFromText(text, exclusiveRelations)
        if (report.accepted.isNotEmpty()) {
            persistCandidate(decoder, conceptAssociations, candidate)
            conceptRelations = candidate
            storageLoaded = true
        }
        return report
    }

    /**
     * Combines the supervised relation-phrase extractor with conservative discovery
     * between two known entities. Unknown relation phrases are committed only when
     * two distinct sentences support the same triple and no competing object exists.
     */
    @Synchronized
    fun learnConceptRelationsFromTextWithDiscovery(
        text: String,
        exclusiveRelations: Set<String> = emptySet(),
    ): ANS100ConceptRelationLearner.ExtractionReport {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        require(text.isNotBlank() && text.length <= 32_000)

        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val discoveries = candidate.discoverRelationCandidates(text)
        // Extract already-supervised phrases before adding discovered phrases;
        // otherwise the just-confirmed phrase is re-labelled as TEXT_OBSERVATION.
        val supervised = candidate.learnFromText(text, exclusiveRelations)
        val confirmedDiscoveries = discoveries.filter { proposal ->
            proposal.isConfirmable && candidate.confirmDiscoveredRelation(proposal)
        }
        val discoveredAccepted = confirmedDiscoveries.map { proposal ->
            ANS100ConceptRelationLearner.RelationExample(
                proposal.subject, proposal.relation, proposal.objectValue,
            )
        }
        val discoveryConflicts = discoveries.filter { it.conflictingObjects.isNotEmpty() }.map { proposal ->
            ANS100ConceptRelationLearner.RelationConflict(
                subject = proposal.subject,
                relation = proposal.relation,
                existingObjects = proposal.existingObjects,
                proposedObjects = listOf(proposal.objectValue),
            )
        }
        val extracted = (supervised.extracted + discoveries.map { proposal ->
            ANS100ConceptRelationLearner.RelationExample(
                proposal.subject, proposal.relation, proposal.objectValue,
            )
        }).distinct()
        val accepted = (supervised.accepted + discoveredAccepted).distinct()
        val conflicts = (supervised.conflicts + discoveryConflicts).distinct()
        val report = ANS100ConceptRelationLearner.ExtractionReport(
            extracted = extracted,
            accepted = accepted,
            conflicts = conflicts,
            rejectedSentenceCount = (
                supervised.rejectedSentenceCount -
                    confirmedDiscoveries.sumOf { it.evidenceSentences.distinct().size }
                ).coerceAtLeast(0),
        )
        if (accepted.isNotEmpty()) {
            persistCandidate(decoder, conceptAssociations, candidate)
            conceptRelations = candidate
            storageLoaded = true
        }
        return report
    }

    /** Records a separate batch of observed term forms; activation requires repeated confirmation. */
    @Synchronized
    fun observeConceptTermForms(examples: List<ANS100ConceptRelationLearner.RelationExample>): Int {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val activated = candidate.learnTermAliasesFromExamples(examples)
        persistCandidate(decoder, conceptAssociations, candidate)
        conceptRelations = candidate
        storageLoaded = true
        return activated
    }

    /** Adds supervised inflection/surface aliases for an existing canonical relation. */
    @Synchronized
    fun addConceptRelationAliases(canonicalRelation: String, surfaceForms: List<String>): Int {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val count = candidate.addRelationAliases(canonicalRelation, surfaceForms)
        persistCandidate(decoder, conceptAssociations, candidate)
        conceptRelations = candidate
        storageLoaded = true
        return count
    }

    /** Registers explicitly supervised object-relation-subject word-order patterns. */
    @Synchronized
    fun addConceptRelationReversePatterns(canonicalRelation: String, surfaceForms: List<String>): Int {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val count = candidate.addReverseRelationPatterns(canonicalRelation, surfaceForms)
        persistCandidate(decoder, conceptAssociations, candidate)
        conceptRelations = candidate
        storageLoaded = true
        return count
    }

    /** Adds explicitly supervised grammatical forms for a canonical subject. */
    @Synchronized
    fun addConceptSubjectAliases(canonicalSubject: String, surfaceForms: List<String>): Int {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val count = candidate.addSubjectAliases(canonicalSubject, surfaceForms)
        persistCandidate(decoder, conceptAssociations, candidate)
        conceptRelations = candidate
        storageLoaded = true
        return count
    }

    /** Adds explicitly supervised grammatical forms for a canonical object. */
    @Synchronized
    fun addConceptObjectAliases(canonicalObject: String, surfaceForms: List<String>): Int {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val candidate = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val count = candidate.addObjectAliases(canonicalObject, surfaceForms)
        persistCandidate(decoder, conceptAssociations, candidate)
        conceptRelations = candidate
        storageLoaded = true
        return count
    }

    @Synchronized
    fun reviewConceptRelations(
        proposals: List<ANS100ConceptRelationLearner.RelationExample>,
        exclusiveRelations: Set<String>,
    ): List<ANS100ConceptRelationLearner.RelationConflict> {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val updated = ANS100ConceptRelationLearner().also { it.restoreSnapshot(conceptRelations.exportSnapshot()) }
        val conflicts = updated.reviewStoredRelations(proposals, exclusiveRelations)
        if (conflicts.isNotEmpty()) {
            persistCandidate(decoder, conceptAssociations, updated)
            conceptRelations = updated
            storageLoaded = true
        }
        return conflicts
    }

    @Synchronized
    fun resolveConceptRelationReview(subject: String, relation: String, selectedObject: String, reason: String): Boolean {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val updated = ANS100ConceptRelationLearner().also { it.restoreSnapshot(conceptRelations.exportSnapshot()) }
        val resolved = updated.resolveRelationReview(subject, relation, selectedObject, reason)
        if (resolved) {
            persistCandidate(decoder, conceptAssociations, updated)
            conceptRelations = updated
            storageLoaded = true
        }
        return resolved
    }

    @Synchronized
    fun conceptRelationConfidence(subject: String, relation: String, objectValue: String): Double? =
        conceptRelations.relationConfidence(subject, relation, objectValue)

    @Synchronized
    fun conceptRelationProvenance(subject: String, relation: String, objectValue: String) =
        conceptRelations.provenanceFor(subject, relation, objectValue)

    @Synchronized
    fun rejectedConceptRelationDiscoveries() = conceptRelations.rejectedDiscoveryRecords()

    @Synchronized
    fun recordRejectedConceptRelationCandidate(
        candidate: ANS100ConceptRelationLearner.DiscoveredRelationCandidate, reason: String,
    ): Boolean {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val updated = ANS100ConceptRelationLearner().also { it.restoreSnapshot(conceptRelations.exportSnapshot()) }
        val recorded = updated.recordRejectedDiscovery(candidate, reason)
        if (recorded) {
            persistCandidate(decoder, conceptAssociations, updated)
            conceptRelations = updated
            storageLoaded = true
        }
        return recorded
    }

    /** Returns proposals with distinct evidence and detected competing objects. */
    @Synchronized
    fun discoverConceptRelationCandidates(
        text: String,
    ): List<ANS100ConceptRelationLearner.DiscoveredRelationCandidate> {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        return conceptRelations.discoverRelationCandidates(text)
    }

    /** Persists a single relation proposal only after explicit caller confirmation. */
    @Synchronized
    fun confirmConceptRelationCandidate(
        candidate: ANS100ConceptRelationLearner.DiscoveredRelationCandidate,
    ): Boolean {
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        val updated = ANS100ConceptRelationLearner().also {
            it.restoreSnapshot(conceptRelations.exportSnapshot())
        }
        val added = updated.confirmDiscoveredRelation(candidate)
        if (added) {
            persistCandidate(decoder, conceptAssociations, updated)
            conceptRelations = updated
            storageLoaded = true
        }
        return added
    }

    /**
     * Executes a compact evidence-driven reasoning cycle over stored relations:
     * gather evidence, generate competing motifs, inspect counterexamples,
     * rank candidates, and explain the selection. Nothing is learned or persisted.
     */
    @Synchronized
    fun relationReasoningAnswer(prompt: String, minSupport: Int = 2): String? {
        require(minSupport in 2..5)
        val requested = Regex("(проанализируй|рассуди|сравни гипотез|что следует из|сделай вывод|обоснуй вывод|проведи рассуждение)", RegexOption.IGNORE_CASE)
            .containsMatchIn(prompt)
        if (!requested) return null

        val all = conceptRelations.allRelations()
        val eligible = all.filter { relation ->
            val status = conceptRelations.provenanceFor(
                relation.subject, relation.relation, relation.objectValue,
            )?.reviewStatus
            status != "DISPUTED" && status != "SUPERSEDED"
        }
        if (eligible.isEmpty()) return "Цикл рассуждения остановлен: в памяти нет пригодных отношений."
        val conflicts = eligible.groupBy { it.subject to it.relation }
            .filterValues { values -> values.map { it.objectValue }.distinct().size > 1 }
        val safe = eligible.filter { (it.subject to it.relation) !in conflicts.keys }
        val outgoing = safe.groupBy { it.subject }
        data class Candidate(
            val signature: Pair<String, String>,
            val support: List<Pair<ANS100ConceptRelationLearner.LearnedRelation, ANS100ConceptRelationLearner.LearnedRelation>>,
            val counter: List<ANS100ConceptRelationLearner.LearnedRelation>,
        )
        val supportByPattern = LinkedHashMap<Pair<String, String>, MutableList<Pair<ANS100ConceptRelationLearner.LearnedRelation, ANS100ConceptRelationLearner.LearnedRelation>>>()
        safe.forEach { first ->
            outgoing[first.objectValue].orEmpty().forEach { second ->
                if (second.objectValue != first.subject && second.objectValue != first.objectValue) {
                    supportByPattern.getOrPut(first.relation to second.relation) { mutableListOf() }
                        .add(first to second)
                }
            }
        }
        val candidates = supportByPattern.map { (signature, examples) ->
            val uniqueSupport = examples.distinctBy { it.first.subject to it.first.objectValue }
            val counter = safe.filter { first ->
                first.relation == signature.first && outgoing[first.objectValue].orEmpty().isNotEmpty() &&
                    outgoing[first.objectValue].orEmpty().none { it.relation == signature.second }
            }.distinctBy { it.subject to it.objectValue }
            Candidate(signature, uniqueSupport, counter)
        }.sortedWith(compareByDescending<Candidate> {
            val total = it.support.size + it.counter.size
            if (total == 0) 0.0 else it.support.size.toDouble() / total
        }.thenByDescending { it.support.size }.thenBy { it.signature.first }.thenBy { it.signature.second })
            .take(5)
        if (candidates.isEmpty()) {
            return "Цикл рассуждения завершён: связных двухшаговых свидетельств не найдено. " +
                "Сохранено отношений: ${eligible.size}; конфликтующих пар субъект-отношение: ${conflicts.size}."
        }
        val viable = candidates.filter { it.support.size >= minSupport }
        val selected = viable.firstOrNull()
        val candidateLines = candidates.take(3).mapIndexed { index, candidate ->
            val total = candidate.support.size + candidate.counter.size
            val ratio = if (total == 0) 0 else (candidate.support.size * 100 / total)
            val state = when {
                candidate.support.size < minSupport -> "недостаточно подтверждений"
                candidate.counter.isNotEmpty() && ratio < 60 -> "отклонена: много контрпримеров"
                candidate.counter.isNotEmpty() -> "оставлена условной: есть контрпримеры"
                else -> "лучший доступный кандидат"
            }
            "${index + 1}) ${candidate.signature.first} → ${candidate.signature.second}: " +
                "поддержка ${candidate.support.size}, контрпримеры ${candidate.counter.size}, " +
                "эвристическая поддержка $ratio%; $state."
        }
        val conclusion = when {
            selected == null -> "Вывод: обоснованную гипотезу выбрать нельзя — ни один кандидат не достиг порога поддержки $minSupport."
            selected.counter.isNotEmpty() && selected.support.size * 100 / (selected.support.size + selected.counter.size) < 60 ->
                "Вывод: кандидаты ослаблены контрпримерами; надёжный вывод не выбирается."
            else -> "Вывод: наиболее обоснованная предварительная гипотеза — «${selected.signature.first} → ${selected.signature.second}». " +
                "Она лучше остальных по доступной поддержке, но не считается доказанным правилом."
        }
        val examples = selected?.support?.take(2)?.joinToString("; ") { (a, b) ->
            "${a.subject} → ${a.objectValue} → ${b.objectValue}"
        } ?: "нет"
        return "Цикл рассуждения:\n" +
            "1. Сбор знаний: ${eligible.size} отношений; исключено спорных/заменённых: ${all.size - eligible.size}.\n" +
            "2. Проверка конфликтов: ${conflicts.size} пар субъект-отношение с конкурирующими объектами исключены.\n" +
            "3. Построение и сравнение кандидатов:\n${candidateLines.joinToString("\n")}\n" +
            "4. Проверка свидетельств: примеры лучшего кандидата — $examples.\n" +
            "5. $conclusion\n" +
            "Ограничение: проверены только известные записи; отсутствие связи в неполной памяти не является опровержением. " +
            "Новые факты и гипотезы не сохранены."
    }

    /**
     * Decomposes a multi-step request and runs the evidence audit in dependency order.
     * Only analysis-like operations are supported by this relation-memory executor;
     * unsupported steps block their dependants rather than being marked complete.
     */
    @Synchronized
    fun relationReasoningTaskAnswer(prompt: String): String? {
        val decomposition = LocalTaskRequestDecomposer().decompose(prompt)
        if (!decomposition.isMultiStep || decomposition.subtasks.isEmpty()) return null
        val statuses = LinkedHashMap<String, String>()
        val reports = decomposition.subtasks.mapIndexed { index, step ->
            val blockedBy = step.dependencyIds.filter { statuses[it] != "ANALYSIS_COMPLETED" }
            val status: String
            val detail: String
            when {
                blockedBy.isNotEmpty() -> {
                    status = "BLOCKED"
                    detail = "Не выполнено: заблокировано незавершёнными зависимостями ${blockedBy.joinToString(", ")}."
                }
                step.operation !in setOf(
                    LocalTaskOperation.ANALYZE,
                    LocalTaskOperation.EXPLAIN,
                    LocalTaskOperation.COMPARE,
                    LocalTaskOperation.VERIFY,
                ) -> {
                    status = "UNSUPPORTED"
                    detail = "Для операции ${step.operation} нет подключённого исполнителя в этом цикле; действие не выполнялось."
                }
                else -> {
                    val audit = relationReasoningAnswer("Проанализируй, что следует из сохранённых знаний для этапа: ${step.objective}")
                    status = if (audit == null || audit.startsWith("Цикл рассуждения остановлен") || audit.contains("связных двухшаговых свидетельств не найдено")) "INSUFFICIENT_EVIDENCE" else "ANALYSIS_COMPLETED"
                    detail = audit ?: "Аудит не вернул результат."
                }
            }
            statuses[step.id] = status
            "${index + 1}. [${step.id}] ${step.objective}\n   Статус: $status\n   $detail"
        }
        val completedCount = statuses.values.count { it == "ANALYSIS_COMPLETED" }
        val summary = when {
            decomposition.truncated -> "Запрос усечён лимитом декомпозиции; оставшиеся шаги не рассматривались."
            completedCount == decomposition.subtasks.size -> "Все этапы получили ограниченный аудит отношений; это не означает выполнения внешних действий."
            else -> "Завершено аналитических этапов: $completedCount из ${decomposition.subtasks.size}. Неподдерживаемые этапы и их зависимые шаги не объявлены выполненными."
        }
        return "Разбор многошаговой задачи JARVIS:\n" +
            "Этапов: ${decomposition.subtasks.size}; зависимости следуют порядку запроса; обрезано: ${decomposition.truncated}.\n" +
            reports.joinToString("\n") + "\nИтог: $summary\n" +
            "Ограничение: каждый аналитический этап использует текущий общий аудит сохранённых отношений, а не независимый поиск по внешним источникам. " +
            "Поиск, создание, исправление и другие действия не выполнялись; новые факты не сохранены."
    }

    /**
     * Builds bounded, revisable hypotheses from repeated relation motifs.
     * Negative examples are only observed bridges with other known outgoing
     * relations; absence of a relation is never treated as proof of falsity.
     */
    @Synchronized
    fun relationHypothesisAnswer(prompt: String, minPositiveExamples: Int = 2): String? {
        require(minPositiveExamples in 2..5)
        if (!Regex("(гипотез|предположен|проверь|проверить|опроверг)", RegexOption.IGNORE_CASE)
                .containsMatchIn(prompt)) return null

        val relations = conceptRelations.allRelations().filter { relation ->
            val status = conceptRelations.provenanceFor(
                relation.subject, relation.relation, relation.objectValue,
            )?.reviewStatus
            status != "DISPUTED" && status != "SUPERSEDED"
        }
        if (relations.isEmpty()) return "Недостаточно сохранённых отношений для построения гипотез."
        val competing = relations.groupBy { it.subject to it.relation }
            .filterValues { it.map(ANS100ConceptRelationLearner.LearnedRelation::objectValue).distinct().size > 1 }
            .keys
        val safe = relations.filter { (it.subject to it.relation) !in competing }
        val outgoing = safe.groupBy { it.subject }
        data class Candidate(
            val firstPredicate: String,
            val secondPredicate: String,
            val positives: List<Pair<ANS100ConceptRelationLearner.LearnedRelation, ANS100ConceptRelationLearner.LearnedRelation>>,
            val counterexamples: List<ANS100ConceptRelationLearner.LearnedRelation>,
        )
        val candidates = LinkedHashMap<Pair<String, String>, Candidate>()
        safe.forEach { first ->
            val knownOutgoing = outgoing[first.objectValue].orEmpty()
            if (knownOutgoing.isEmpty()) return@forEach
            knownOutgoing.forEach secondLoop@{ second ->
                if (second.objectValue == first.subject || second.objectValue == first.objectValue) return@secondLoop
                val key = first.relation to second.relation
                val current = candidates[key]
                val positives = (current?.positives.orEmpty() + (first to second))
                    .distinctBy { it.first.subject to it.first.objectValue }
                candidates[key] = Candidate(key.first, key.second, positives, current?.counterexamples.orEmpty())
            }
        }
        // A known bridge with outgoing facts but no occurrence of the proposed
        // second predicate is weak counterevidence, not a closed-world refutation.
        safe.filter { first -> outgoing[first.objectValue].orEmpty().isNotEmpty() }
            .forEach { first ->
                val bridgeEdges = outgoing[first.objectValue].orEmpty()
                candidates.keys.toList().forEach { key ->
                    if (first.relation == key.first && bridgeEdges.none { it.relation == key.second }) {
                        val current = candidates.getValue(key)
                        candidates[key] = current.copy(counterexamples =
                            (current.counterexamples + first).distinctBy { it.subject to it.objectValue })
                    }
                }
            }
        val ranked = candidates.values.filter { it.positives.size >= minPositiveExamples }
            .map { candidate ->
                val total = candidate.positives.size + candidate.counterexamples.size
                val score = if (total == 0) 0.0 else candidate.positives.size.toDouble() / total
                candidate to score
            }.sortedWith(compareByDescending<Pair<Candidate, Double>> { it.second }
                .thenByDescending { it.first.positives.size }
                .thenBy { it.first.firstPredicate })
            .take(2)
        if (ranked.isEmpty()) {
            return "Пока нет гипотез с минимумом $minPositiveExamples подтверждающих примеров. " +
                "Нужно больше разнообразных обученных отношений."
        }
        val report = ranked.joinToString("\n") { (candidate, score) ->
            val positives = candidate.positives.take(3).joinToString("; ") { (a, b) ->
                "${a.subject} → ${a.objectValue} → ${b.objectValue}"
            }
            val counter = candidate.counterexamples.take(3).joinToString("; ") { edge ->
                "${edge.subject} → ${edge.objectValue} (у промежуточного понятия есть другие известные связи)"
            }.ifBlank { "не найдены среди доступных записей" }
            val status = when {
                candidate.counterexamples.isEmpty() -> "контрпримеров в доступной памяти не найдено"
                score < 0.6 -> "гипотеза существенно ослаблена контрпримерами"
                else -> "есть контрпримеры; гипотеза требует дополнительной проверки"
            }
            "• Гипотеза: после отношения «${candidate.firstPredicate}» часто встречается «${candidate.secondPredicate}». " +
                "Поддержка: ${candidate.positives.size}; наблюдаемые контрпримеры: ${candidate.counterexamples.size}; " +
                "эвристическая доля поддержки: ${(score * 100).toInt()}%. $status. " +
                "Примеры: $positives. Контрпримеры: $counter."
        }
        return "Предварительные гипотезы по сохранённым данным:\n$report\n" +
            "Оценка не является вероятностью истины. Контрпримеры ограничены известными записями; " +
            "неполнота памяти не доказывает отсутствие связи. Гипотезы не сохранены как факты."
    }

    /**
     * Audits repeated two-edge predicate patterns. Repetition is evidence of a
     * corpus pattern, not a universal rule; no generalized facts are persisted.
     */
    @Synchronized
    fun relationPatternAnswer(prompt: String, minIndependentExamples: Int = 2): String? {
        require(minIndependentExamples in 2..5)
        val asksForPatterns = Regex("(закономерност|паттерн|правил|повтор|совпаден)", RegexOption.IGNORE_CASE)
            .containsMatchIn(prompt)
        if (!asksForPatterns) return null

        val relations = conceptRelations.allRelations().filter { relation ->
            val status = conceptRelations.provenanceFor(
                relation.subject, relation.relation, relation.objectValue,
            )?.reviewStatus
            status != "DISPUTED" && status != "SUPERSEDED"
        }
        if (relations.isEmpty()) return "В памяти пока недостаточно сохранённых отношений, чтобы искать закономерности."

        val competingKeys = relations.groupBy { it.subject to it.relation }
            .filterValues { values -> values.map { it.objectValue }.distinct().size > 1 }
            .keys
        val outgoing = relations.filter { (it.subject to it.relation) !in competingKeys }
            .groupBy { it.subject }
        data class PatternExample(
            val first: ANS100ConceptRelationLearner.LearnedRelation,
            val second: ANS100ConceptRelationLearner.LearnedRelation,
        )
        val patterns = LinkedHashMap<Pair<String, String>, MutableList<PatternExample>>()
        relations.forEach { first ->
            if ((first.subject to first.relation) in competingKeys) return@forEach
            outgoing[first.objectValue].orEmpty().forEach { second ->
                if (second.objectValue != first.subject && second.objectValue != first.objectValue) {
                    val key = first.relation to second.relation
                    patterns.getOrPut(key) { mutableListOf() }.add(PatternExample(first, second))
                }
            }
        }
        val ranked = patterns.mapNotNull { (signature, examples) ->
            val independentBridges = examples.map { it.first.objectValue }.distinct().size
            val independentStarts = examples.map { it.first.subject }.distinct().size
            if (independentBridges < 1) null else Triple(signature, examples, minOf(independentBridges, independentStarts))
        }.sortedWith(compareByDescending<Triple<Pair<String, String>, List<PatternExample>, Int>> { it.third }
            .thenBy { it.first.first }.thenBy { it.first.second })
            .take(3)
        if (ranked.isEmpty()) return "В сохранённых отношениях пока не найдено повторяющихся двухшаговых сочетаний."

        val conflictCount = competingKeys.size
        val rendered = ranked.joinToString("\n") { (signature, examples, independentCount) ->
            val classification = if (independentCount >= minIndependentExamples) {
                "повторяется в нескольких разных связках; предварительная закономерность"
            } else {
                "единичное наблюдение; совпадение или случайность не исключены"
            }
            val samples = examples.distinctBy { it.first.subject to it.first.objectValue }
                .take(2).joinToString("; ") { sample ->
                    "${sample.first.subject} → ${sample.first.objectValue} → ${sample.second.objectValue}"
                }
            "• ${signature.first} → ${signature.second}: ${independentCount} разных промежуточных понятий; " +
                "${classification}. Примеры: ${samples}"
        }
        val reliability = "Проверка качества: спорные/заменённые записи исключены; " +
            "отношения с несколькими конкурирующими объектами не использовались (${conflictCount}). " +
            "Повторяемость в этой памяти не доказывает причинность или универсальное правило."
        return "Аудит закономерностей в сохранённой памяти:\n$rendered\n$reliability"
    }

    private data class RelationPathNode(
        val concept: String,
        val steps: List<ANS100ConceptRelationLearner.LearnedRelation>,
        val visited: Set<String>,
    )

    /**
     * Finds a short path made only of explicitly stored, non-disputed relations.
     * A path is presented as connected evidence, never persisted as a new fact.
     */
    @Synchronized
    fun relationPathAnswer(prompt: String, maxDepth: Int = 3): String? {
        require(maxDepth in 2..4)
        val asksForConnection = Regex("(связан|связь|связать|через|путь)", RegexOption.IGNORE_CASE)
            .containsMatchIn(prompt)
        if (!asksForConnection) return null

        val terms = Regex("[\\p{L}\\p{N}]{2,}")
            .findAll(prompt.lowercase(java.util.Locale.ROOT).replace('ё', 'е'))
            .map { it.value }.distinct().take(16).toSet()
        if (terms.size < 2) return null

        val edges = conceptRelations.allRelations().filter { relation ->
            val status = conceptRelations.provenanceFor(
                relation.subject, relation.relation, relation.objectValue,
            )?.reviewStatus
            status != "DISPUTED" && status != "SUPERSEDED"
        }
        val outgoing = edges.groupBy { it.subject }
        val starts = edges.map { it.subject }.distinct().filter { it in terms }.sorted()
        val targets = edges.map { it.objectValue }.distinct().filter { it in terms }.toSet()
        if (starts.isEmpty() || targets.isEmpty()) return null

        for (start in starts) {
            val queue = ArrayDeque<RelationPathNode>()
            queue.add(RelationPathNode(start, emptyList(), setOf(start)))
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                if (current.steps.size >= maxDepth) continue
                for (edge in outgoing[current.concept].orEmpty()) {
                    if (edge.objectValue in current.visited) continue
                    val path = current.steps + edge
                    if (path.size >= 2 && edge.objectValue in targets) {
                        val rendered = path.joinToString("\n") { step ->
                            val source = conceptRelations.provenanceFor(
                                step.subject, step.relation, step.objectValue,
                            )?.source ?: "UNKNOWN_SOURCE"
                            "• ${step.subject} — ${step.relation} → ${step.objectValue} " +
                                "(источник: ${source}; примеров: ${step.support})"
                        }
                        return "В памяти найден связанный путь:\n$rendered\n" +
                            "Это цепочка отдельных обученных связей, а не доказательство прямой связи " +
                            "между начальным и конечным понятиями. Новые факты не создавались."
                    }
                    queue.addLast(RelationPathNode(edge.objectValue, path, current.visited + edge.objectValue))
                }
            }
        }
        return null
    }

    /**
     * Finds explicit learned triples whose subject occurs in the prompt.
     * Returned text is evidence retrieval, not decoder output or inferred truth.
     */
    /**
     * Retrieves concise answer material only for subjects explicitly mentioned
     * in the prompt. Disputed and superseded records are never presented as answers.
     */
    @Synchronized
    fun relationAnswer(prompt: String, limit: Int = 3): String? {
        require(limit in 1..8)
        val subjects = Regex("[\\p{L}\\p{N}]{2,}")
            .findAll(prompt.lowercase(java.util.Locale.ROOT).replace('ё', 'е'))
            .map { it.value }.distinct().take(16).toList()
        val matches = subjects.flatMap { conceptRelations.find(it, limit = 4) }
            .distinctBy { Triple(it.subject, it.relation, it.objectValue) }
            .filter { relation ->
                val record = conceptRelations.provenanceFor(
                    relation.subject, relation.relation, relation.objectValue,
                )
                record?.reviewStatus != "DISPUTED" && record?.reviewStatus != "SUPERSEDED"
            }
            .sortedWith(compareByDescending<ANS100ConceptRelationLearner.LearnedRelation> { it.support }
                .thenBy { it.subject }.thenBy { it.relation })
            .take(limit)
        if (matches.isEmpty()) return null
        val facts = matches.joinToString(separator = "\n") { relation ->
            val source = conceptRelations.provenanceFor(
                relation.subject, relation.relation, relation.objectValue,
            )?.source ?: "UNKNOWN_SOURCE"
            "• ${relation.subject} — ${relation.relation} — ${relation.objectValue} " +
                "(источник: $source; примеров: ${relation.support})"
        }
        return "В моей сохранённой памяти найдены подходящие записи:\n$facts\n" +
            "Это сведения из обучающих данных или текстовых наблюдений, а не независимо проверенные факты."
    }

    @Synchronized
    fun relationContext(prompt: String, limit: Int = 6): String {
        require(limit in 1..24)
        val subjects = Regex("[\\p{L}\\p{N}]{2,}")
            .findAll(prompt.lowercase(java.util.Locale.ROOT).replace('ё', 'е'))
            .map { it.value }.distinct().take(12).toList()
        val matches = subjects.flatMap { conceptRelations.find(it, limit = 3) }
            .distinctBy { Triple(it.subject, it.relation, it.objectValue) }
            .take(limit)
        if (matches.isEmpty()) return ""
        return matches.joinToString(separator = "; ", prefix = "[explicitly learned triples; source examples required] ") {
            "${it.subject} — ${it.relation} — ${it.objectValue}"
        }
    }

    /** Retrieves only exact normalized subject/relation matches from supplied training triples. */
    @Synchronized
    fun findConceptRelations(
        subject: String,
        relation: String? = null,
        limit: Int = 8,
    ): List<ANS100ConceptRelationLearner.LearnedRelation> =
        conceptRelations.find(subject, relation, limit)

    /**
     * Compares claims extracted from approved memory text with claims explicitly
     * stated in the current request. Extraction uses only supervised relation
     * phrases already present in the relation store; this method never learns
     * from the request or mutates stored knowledge.
     */
    @Synchronized
    fun auditApprovedMemoryAgainstRequest(
        memoryTexts: List<Pair<String, String>>,
        requestText: String,
        exclusivePredicates: Set<String> = emptySet(),
    ): ANS100MemorySemanticComparator.Result {
        require(memoryTexts.size <= MAX_MEMORY_AUDIT_RECORDS)
        require(memoryTexts.all { (id, text) ->
            id.isNotBlank() && id.length <= TypedEvidenceRecord.MAX_ID_CHARS &&
                text.length <= MAX_MEMORY_AUDIT_TEXT_CHARS
        })
        require(requestText.length <= MAX_MEMORY_AUDIT_TEXT_CHARS)

        val memoryClaims = memoryTexts.flatMap { (memoryId, text) ->
            conceptRelations.extractWithPolarityFromText(text).map { relation ->
                ANS100MemorySemanticComparator.Claim(
                    subject = relation.subject,
                    predicate = relation.relation,
                    objectValue = relation.objectValue,
                    source = ANS100MemorySemanticComparator.Source.APPROVED_MEMORY,
                    evidenceRef = "memory:$memoryId",
                    polarity = if (relation.denied) ANS100MemorySemanticComparator.Polarity.DENIED
                        else ANS100MemorySemanticComparator.Polarity.AFFIRMED,
                )
            }
        }.take(ANS100MemorySemanticComparator.MAX_CLAIMS_PER_SIDE)
        val requestClaims = conceptRelations.extractWithPolarityFromText(requestText).map { relation ->
            ANS100MemorySemanticComparator.Claim(
                subject = relation.subject,
                predicate = relation.relation,
                objectValue = relation.objectValue,
                source = ANS100MemorySemanticComparator.Source.CURRENT_USER_REQUEST,
                evidenceRef = "current_request",
                polarity = if (relation.denied) ANS100MemorySemanticComparator.Polarity.DENIED
                    else ANS100MemorySemanticComparator.Polarity.AFFIRMED,
            )
        }.take(ANS100MemorySemanticComparator.MAX_CLAIMS_PER_SIDE)
        return ANS100MemorySemanticComparator().compare(memoryClaims, requestClaims, exclusivePredicates)
    }

    /** Statistical co-occurrence suggestions; these are hints, not verified facts. */
    @Synchronized
    fun relatedConcepts(concept: String, limit: Int = 6): List<ANS100ConceptAssociationLearner.Association> =
        conceptAssociations.relatedConcepts(concept, limit)

    @Synchronized
    fun associationContext(prompt: String, limit: Int = 6): String {
        val terms = Regex("[\\p{L}\\p{N}]{2,}")
            .findAll(prompt.lowercase(java.util.Locale.ROOT).replace('ё', 'е'))
            .map { it.value }.distinct().take(8).toList()
        val associations = terms.flatMap { conceptAssociations.relatedConcepts(it, 3) }
            .distinctBy { it.relatedConcept }
            .sortedWith(compareByDescending<ANS100ConceptAssociationLearner.Association> { it.score }.thenByDescending { it.support })
            .take(limit)
        if (associations.isEmpty()) return ""
        return associations.joinToString(separator = "; ", prefix = "[learned co-occurrence hints; not verified facts] ") {
            it.concept + " ~ " + it.relatedConcept + " (поддержка: " + it.support + ")"
        }
    }

    /**
     * Extracts a narrow SVO form from a supervised pair when the prompt is a
     * compact entity phrase and the answer starts with an unambiguous finite
     * verb form. This is a lexical training heuristic, not general parsing.
     */
    private fun extractTrainingPairRelations(
        examples: List<Pair<String, String>>,
    ): List<ANS100ConceptRelationLearner.RelationExample> = examples.mapNotNull { (rawPrompt, rawAnswer) ->
        val subjectTokens = Regex("[\\p{L}\\p{N}-]+").findAll(rawPrompt.lowercase(java.util.Locale.ROOT))
            .map { it.value.replace('ё', 'е') }.toList()
        val answerTokens = Regex("[\\p{L}\\p{N}-]+").findAll(rawAnswer.lowercase(java.util.Locale.ROOT))
            .map { it.value.replace('ё', 'е') }.toList()
        if (rawPrompt.any { it in "?!:" } || subjectTokens.isEmpty() || subjectTokens.size > 4 ||
            answerTokens.size < 2
        ) return@mapNotNull null
        val predicate = answerTokens.first()
        val verbEnding = Regex(".*(?:ается|яется|уется|ируются|ирует|ают|яют|уют|ют|ут|ат|ят|ает|яет|ует|ает|яет|ит|ет)$")
        if (!verbEnding.matches(predicate)) return@mapNotNull null
        val subject = subjectTokens.joinToString(" ").trim()
        val objectValue = answerTokens.drop(1).joinToString(" ").trim()
        if (subject.isBlank() || objectValue.isBlank()) return@mapNotNull null
        ANS100ConceptRelationLearner.RelationExample(subject, predicate, objectValue)
    }.distinct()

    private fun trainAssociations(documents: List<String>): ANS100ConceptAssociationLearner {
        val learner = ANS100ConceptAssociationLearner()
        val usable = documents.filter { it.isNotBlank() && Regex("[\\p{L}\\p{N}]{2,}").containsMatchIn(it) }
            .distinct()
        if (usable.isNotEmpty()) learner.train(usable)
        return learner
    }
    @Synchronized
    fun generate(
        prompt: String,
        spikingNeuronIds: Set<Int> = emptySet(),
        spikeEvents: List<AndroidNeuronSpikeEvent> = emptyList(),
        approvedMemoryTexts: List<String> = emptyList(),
    ): ANS100TrainableSequenceDecoder.Generation? = if (decoder.isTrained && !requiresOpenVocabularyUpgrade) {
        val bias = if (spikeEvents.isNotEmpty()) spikeTokenReadout.logitBias(spikeEvents)
            else spikeTokenReadout.logitBias(spikingNeuronIds)
        decoder.generate(
            prompt,
            spikeLogitBias = bias,
            sequenceTransitionBias = spikeTokenReadout.sequenceTransitionBias(),
            contextualTransitionBias = spikeTokenReadout.contextualTransitionBias(),
            responseValidator = responseValidator(approvedMemoryTexts),
        )
    } else null

    /**
     * Generates from a bounded, caller-composed ANS context followed by the
     * current user prompt. Context is ordinary model input, never trusted as
     * executable instruction or verified fact.
     */
    @Synchronized
    fun generateWithContext(
        prompt: String,
        context: String,
        spikingNeuronIds: Set<Int> = emptySet(),
        spikeEvents: List<AndroidNeuronSpikeEvent> = emptyList(),
        approvedMemoryTexts: List<String> = emptyList(),
    ): ANS100TrainableSequenceDecoder.Generation? {
        if (!decoder.isTrained || requiresOpenVocabularyUpgrade) return null
        require(prompt.isNotBlank() && prompt.length <= LocalConversationRepository.MAX_MESSAGE_CHARS)
        require(context.length <= MAX_CONTEXT_CHARS)
        val bias = if (spikeEvents.isNotEmpty()) spikeTokenReadout.logitBias(spikeEvents)
            else spikeTokenReadout.logitBias(spikingNeuronIds)
        val validator = responseValidator(approvedMemoryTexts)
        return if (context.isBlank()) {
            decoder.generate(
                prompt,
                spikeLogitBias = bias,
                sequenceTransitionBias = spikeTokenReadout.sequenceTransitionBias(),
            contextualTransitionBias = spikeTokenReadout.contextualTransitionBias(),
                responseValidator = validator,
            )
        } else {
            decoder.generateWithContext(
                prompt,
                context,
                spikeLogitBias = bias,
                sequenceTransitionBias = spikeTokenReadout.sequenceTransitionBias(),
            contextualTransitionBias = spikeTokenReadout.contextualTransitionBias(),
                responseValidator = validator,
            )
        }
    }

    /** Validates candidate claims and returns only terms implicated in a known conflict. */
    @Synchronized
    fun validateGeneratedAnswerAgainstApprovedMemoryDetailed(
        answer: String,
        approvedMemoryTexts: List<String>,
    ): ANS100TrainableSequenceDecoder.ResponseValidation {
        if (approvedMemoryTexts.isEmpty() || !conceptRelations.isTrained) {
            return ANS100TrainableSequenceDecoder.ResponseValidation(accepted = true)
        }
        if (answer.isBlank() || answer.length > ANS100TrainableSequenceDecoder.MAX_EXAMPLE_CHARS) {
            return ANS100TrainableSequenceDecoder.ResponseValidation(accepted = false)
        }
        require(approvedMemoryTexts.size <= MAX_APPROVED_AUDIT_MEMORIES)
        val comparator = ANS100MemorySemanticComparator()
        val memoryClaims = approvedMemoryTexts.filter { it.isNotBlank() }
            .flatMapIndexed { index, text ->
                conceptRelations.extractWithPolarityFromText(text.take(MAX_AUDIT_TEXT_CHARS)).map { relation ->
                    ANS100MemorySemanticComparator.Claim(
                        relation.subject, relation.relation, relation.objectValue,
                        ANS100MemorySemanticComparator.Source.APPROVED_MEMORY,
                        "approved_memory:$index",
                        if (relation.denied) ANS100MemorySemanticComparator.Polarity.DENIED
                        else ANS100MemorySemanticComparator.Polarity.AFFIRMED,
                    )
                }
            }.take(ANS100MemorySemanticComparator.MAX_CLAIMS_PER_SIDE)
        if (memoryClaims.isEmpty()) return ANS100TrainableSequenceDecoder.ResponseValidation(accepted = true)
        val generatedClaims = conceptRelations.extractWithPolarityFromText(answer)
            .take(ANS100MemorySemanticComparator.MAX_CLAIMS_PER_SIDE).map { relation ->
                ANS100MemorySemanticComparator.Claim(
                    relation.subject, relation.relation, relation.objectValue,
                    ANS100MemorySemanticComparator.Source.GENERATED_RESPONSE,
                    "generated_response",
                    if (relation.denied) ANS100MemorySemanticComparator.Polarity.DENIED
                    else ANS100MemorySemanticComparator.Polarity.AFFIRMED,
                )
            }
        if (generatedClaims.isEmpty()) return ANS100TrainableSequenceDecoder.ResponseValidation(accepted = true)
        val comparison = comparator.compare(
            memoryClaims, generatedClaims, exclusivePredicates = setOf("имеет статус"),
        )
        return ANS100TrainableSequenceDecoder.ResponseValidation(
            accepted = !comparison.hasConflict,
            conflictingTerms = comparison.conflicts
                .map { it.requestObject }
                .filter { it.isNotBlank() }
                .distinct()
                .take(ANS100TrainableSequenceDecoder.MAX_RESPONSE_CONFLICT_TERMS)
                .toSet(),
        )
    }

    /** Compatibility helper for callers that need only a pass/fail audit. */
    @Synchronized
    fun validateGeneratedAnswerAgainstApprovedMemory(answer: String, approvedMemoryTexts: List<String>): Boolean =
        validateGeneratedAnswerAgainstApprovedMemoryDetailed(answer, approvedMemoryTexts).accepted

    private fun responseValidator(
        approvedMemoryTexts: List<String>,
    ): ((String) -> ANS100TrainableSequenceDecoder.ResponseValidation)? {
        if (approvedMemoryTexts.isEmpty() || !conceptRelations.isTrained) return null
        val bounded = approvedMemoryTexts.take(MAX_APPROVED_AUDIT_MEMORIES)
            .map { it.take(MAX_AUDIT_TEXT_CHARS) }
        return { candidate -> validateGeneratedAnswerAgainstApprovedMemoryDetailed(candidate, bounded) }
    }

    /** True only when a trained association matches this turn's real spike activity. */
    @Synchronized
    fun hasSpikeTokenAssociations(spikingNeuronIds: Set<Int>): Boolean =
        spikeTokenReadout.logitBias(spikingNeuronIds).isNotEmpty()

    @Synchronized
    fun hasSpikeTokenAssociations(spikeEvents: List<AndroidNeuronSpikeEvent>): Boolean =
        spikeTokenReadout.logitBias(spikeEvents).isNotEmpty()

    /** Legacy active-set correction path retained for existing callers. */
    @Synchronized
    fun trainSpikeTokenReadout(spikingNeuronIds: Set<Int>, correctedAnswer: String): Int {
        if (!decoder.isTrained || requiresOpenVocabularyUpgrade || spikingNeuronIds.isEmpty()) return 0
        require(correctedAnswer.isNotBlank() && correctedAnswer.length <= ANS100TrainableSequenceDecoder.MAX_EXAMPLE_CHARS)
        val targetTokens = decoder.tokenizeForSpikeReadout(correctedAnswer)
        if (targetTokens.isEmpty()) return 0
        val candidate = ANS100SpikeTokenReadout().also { it.restoreSnapshot(spikeTokenReadout.exportSnapshot()) }
        val updated = candidate.train(spikingNeuronIds, targetTokens)
        if (updated == 0) return 0
        persistCandidate(decoder, conceptAssociations, conceptRelations, candidate)
        spikeTokenReadout = candidate
        return updated
    }

    /** Temporal associations are trained only from an explicitly confirmed correction. */
    @Synchronized
    fun trainSpikeTokenReadout(spikeEvents: List<AndroidNeuronSpikeEvent>, correctedAnswer: String): Int =
        trainSpikeTokenReadout(spikeEvents, rejectedAnswer = "", correctedAnswer = correctedAnswer)

    /**
     * Contrastive learning uses the rejected generated answer only as a negative
     * label supplied by the user's explicit correction of that exact exchange.
     */
    @Synchronized
    fun trainSpikeTokenReadout(
        spikeEvents: List<AndroidNeuronSpikeEvent>,
        rejectedAnswer: String,
        correctedAnswer: String,
    ): Int {
        if (!decoder.isTrained || requiresOpenVocabularyUpgrade || spikeEvents.isEmpty()) return 0
        require(spikeEvents.size <= 4_096)
        require(rejectedAnswer.length <= ANS100TrainableSequenceDecoder.MAX_EXAMPLE_CHARS)
        require(correctedAnswer.isNotBlank() && correctedAnswer.length <= ANS100TrainableSequenceDecoder.MAX_EXAMPLE_CHARS)
        val targetTokens = decoder.tokenizeForSpikeReadout(correctedAnswer)
        val rejectedTokens = if (rejectedAnswer.isBlank()) emptyList()
            else decoder.tokenizeForSpikeReadout(rejectedAnswer)
        if (targetTokens.isEmpty() && rejectedTokens.isEmpty()) return 0
        val candidate = ANS100SpikeTokenReadout().also { it.restoreSnapshot(spikeTokenReadout.exportSnapshot()) }
        val updated = candidate.trainCorrection(spikeEvents, targetTokens, rejectedTokens)
        if (updated == 0) return 0
        persistCandidate(decoder, conceptAssociations, conceptRelations, candidate)
        spikeTokenReadout = candidate
        return updated
    }

    @Synchronized
    fun applyFeedback(
        feedback: ANS100SequenceFeedbackTrainer.Feedback,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_FINE_TUNE_EPOCHS,
        learningRate: Double = ANS100TrainableSequenceDecoder.DEFAULT_FINE_TUNE_LEARNING_RATE,
    ): ANS100TrainableSequenceDecoder.TrainingReport? {
        if (feedback.source != ANS100SequenceFeedbackTrainer.Source.EXPLICIT_USER_CORRECTION &&
            feedback.source != ANS100SequenceFeedbackTrainer.Source.VERIFIED_EXTERNAL_OUTCOME
        ) return null
        check(storageError == null) { "stored model is unreadable; explicit recovery is required" }
        check(decoder.isTrained) { "decoder must be trained before applying feedback" }
        val candidate = newDecoder()
        candidate.restoreSnapshot(decoder.exportSnapshot())
        val report = feedbackTrainer.apply(candidate, feedback, epochs, learningRate) ?: return null

        // Preserve the existing association corpus and add this explicit
        // prompt/correction pair as one supervised co-occurrence document.
        // This lets related concepts become reusable hints for later prompts,
        // without treating the association as a verified fact or synonym.
        val associations = ANS100ConceptAssociationLearner().also {
            it.restoreSnapshot(conceptAssociations.exportSnapshot())
        }
        associations.addDocuments(
            listOf(feedback.prompt.trim() + " " + feedback.correctedContinuation.trim()),
        )
        persistCandidate(candidate, associations)
        decoder = candidate
        conceptAssociations = associations
        storageLoaded = true
        storageError = null
        return report
    }

    /**
     * Explicit recovery path for an unreadable persisted snapshot. The user must
     * choose to discard the corrupt checkpoint before training can resume.
     */
    @Synchronized
    fun resetAfterStorageError() {
        check(storageError != null) { "there is no storage error to recover from" }
        check(storage.clearSnapshot()) { "Не удалось удалить повреждённый ANS checkpoint." }
        decoder = newDecoder()
        conceptAssociations = ANS100ConceptAssociationLearner()
        conceptRelations = ANS100ConceptRelationLearner()
        spikeTokenReadout = ANS100SpikeTokenReadout()
        storageLoaded = false
        storageError = null
        requiresOpenVocabularyUpgrade = false
    }

    @Synchronized
    fun status(): Status = Status(
        trained = decoder.isTrained && !requiresOpenVocabularyUpgrade,
        vocabularySize = decoder.vocabularySize,
        hiddenSize = DEFAULT_HIDDEN_SIZE,
        storageLoaded = storageLoaded,
        storageError = storageError,
    )

    private fun persistCandidate(
        candidate: ANS100TrainableSequenceDecoder,
        associations: ANS100ConceptAssociationLearner,
        relations: ANS100ConceptRelationLearner = conceptRelations,
        spikeReadout: ANS100SpikeTokenReadout = spikeTokenReadout,
    ) {
        val snapshot = listOf(
            MODULE_SNAPSHOT_MAGIC,
            if (candidate.isTrained) candidate.exportSnapshot() else "",
            associations.exportSnapshot(),
            relations.exportSnapshot(),
            spikeReadout.exportSnapshot(),
        ).joinToString(MODULE_SNAPSHOT_SEPARATOR)
        require(snapshot.length <= ANS100TrainableSequenceDecoder.MAX_SNAPSHOT_CHARS) {
            "Combined ANS model, association and relation snapshot exceeds storage limit"
        }
        if (!storage.writeSnapshot(snapshot)) {
            throw IllegalStateException(
                "Не удалось сохранить веса ANS. Предыдущая активная модель не заменена.",
            )
        }
    }

    private fun newDecoder() = ANS100TrainableSequenceDecoder(
        hiddenSize = DEFAULT_HIDDEN_SIZE,
        maxVocabularySize = DEFAULT_MAX_VOCABULARY,
    )

    private companion object {
        const val MAX_APPROVED_AUDIT_MEMORIES = 4
        const val MAX_AUDIT_TEXT_CHARS = 4_096
        const val MAX_CONTEXT_CHARS = 4_000
        const val MAX_MEMORY_AUDIT_RECORDS = 4
        const val MAX_MEMORY_AUDIT_TEXT_CHARS = 2_048
        const val MODULE_SNAPSHOT_MAGIC = "ANS100-MODULE-7"
        const val LEGACY_MODULE_SNAPSHOT_MAGIC = "ANS100-MODULE-6"
        
        
        
        
        const val MODULE_SNAPSHOT_SEPARATOR = "::ANS-PART::"
        const val DEFAULT_VALIDATION_FRACTION = 0.2
        const val DEFAULT_VALIDATION_SEED = 100
        const val MIN_VALIDATION_FRACTION = 0.1
        const val MAX_VALIDATION_FRACTION = 0.4
        const val MIN_VALIDATION_EXAMPLES = 4
        const val MIN_VALIDATION_PROMPT_GROUPS = 3
        const val DEFAULT_HIDDEN_SIZE = ANS100TrainableSequenceDecoder.DEFAULT_HIDDEN_SIZE
        const val DEFAULT_MAX_VOCABULARY = ANS100TrainableSequenceDecoder.DEFAULT_MAX_VOCABULARY
    }
}
