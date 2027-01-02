package org.jarvis.ans100.alpha.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64
import java.util.Locale

/**
 * Learns explicit subject-relation-object facts and conservatively extracts
 * further examples from sentences using relation phrases already supplied
 * by training data. Extraction is lexical and never claims full parsing.
 */
class ANS100ConceptRelationLearner {
    data class RelationExample(val subject: String, val relation: String, val objectValue: String)
    data class PolarityRelationExample(
        val subject: String, val relation: String, val objectValue: String, val denied: Boolean,
    )
    data class RelationProvenance(
        val subject: String, val relation: String, val objectValue: String,
        val source: String, val decision: String,
        val evidenceSentences: List<String>, val conflictingObjects: List<String>,
        val reviewStatus: String = "UNREVIEWED",
    )
    /**
     * A proposal inferred only from two unambiguous known-entity mentions.
     * It is never stored automatically; the caller must explicitly confirm it.
     */
    data class DiscoveredRelationCandidate(
        val subject: String,
        val relation: String,
        val objectValue: String,
        val evidenceSentence: String,
        val existingObjects: List<String>,
        val alreadyKnown: Boolean,
        val evidenceSentences: List<String> = listOf(evidenceSentence),
        val conflictingObjects: List<String> = emptyList(),
    ) {
        val supportCount: Int get() = evidenceSentences.distinct().size
        val isConfirmable: Boolean get() = supportCount >= MIN_DISCOVERY_EVIDENCE &&
            conflictingObjects.isEmpty() && !alreadyKnown
    }
    data class LearnedRelation(val subject: String, val relation: String, val objectValue: String, val support: Int)
    data class ExtractionReport(
        val extracted: List<RelationExample>,
        val accepted: List<RelationExample>,
        val conflicts: List<RelationConflict>,
        val rejectedSentenceCount: Int,
    )
    data class RelationConflict(
        val subject: String,
        val relation: String,
        val existingObjects: List<String>,
        val proposedObjects: List<String>,
    )

    private val frequencies = LinkedHashMap<Triple<String, String, String>, Int>()
    private val provenance = LinkedHashMap<Triple<String, String, String>, RelationProvenance>()
    private val rejectedDiscoveryHistory = ArrayList<RelationProvenance>()
    /** Explicitly supervised surface forms mapped to canonical relation labels. */
    private val relationAliases = LinkedHashMap<String, String>()
    /** Explicitly supervised object-relation-subject surface patterns. */
    private val reverseRelationPatterns = LinkedHashMap<String, String>()
    /** Exact, supervised inflections mapped to canonical subjects and objects. */
    private val subjectAliases = LinkedHashMap<String, String>()
    private val objectAliases = LinkedHashMap<String, String>()
    private data class AliasEvidence(val canonical: String, val observations: Set<String>) {
        val confirmations: Int get() = observations.size
    }
    private val subjectAliasEvidence = LinkedHashMap<String, AliasEvidence>()
    private val objectAliasEvidence = LinkedHashMap<String, AliasEvidence>()
    private val blockedSubjectAliases = LinkedHashSet<String>()
    private val blockedObjectAliases = LinkedHashSet<String>()

    val relationCount: Int get() = frequencies.size
    val isTrained: Boolean get() = frequencies.isNotEmpty()

    /** Replaces the relation table atomically after validating every supplied triple. */
    fun train(examples: List<RelationExample>): Int {
        require(examples.isNotEmpty() && examples.size <= MAX_EXAMPLES)
        val candidate = LinkedHashMap<Triple<String, String, String>, Int>()
        examples.forEach { example ->
            val key = normalizedKey(example)
            candidate[key] = (candidate[key] ?: 0) + 1
        }
        require(candidate.size <= MAX_RELATIONS)
        frequencies.clear()
        frequencies.putAll(candidate)
        provenance.clear()
        candidate.keys.forEach { key -> provenance[key] = RelationProvenance(key.first, key.second, key.third, "TRAINING_DATA", "ACCEPTED", emptyList(), emptyList()) }
        rejectedDiscoveryHistory.clear()
        // Replacing the fact table invalidates all supervised mappings tied to its old terms.
        relationAliases.clear()
        reverseRelationPatterns.clear()
        subjectAliases.clear()
        objectAliases.clear()
        subjectAliasEvidence.clear()
        objectAliasEvidence.clear()
        blockedSubjectAliases.clear()
        blockedObjectAliases.clear()
        return frequencies.size
    }

    /** Merges additional examples while retaining existing support counts. */
    fun add(examples: List<RelationExample>): Int {
        require(examples.isNotEmpty() && examples.size <= MAX_EXAMPLES)
        val additions = LinkedHashMap<Triple<String, String, String>, Int>()
        examples.forEach { example ->
            val key = normalizedKey(example)
            additions[key] = (additions[key] ?: 0) + 1
        }
        require((frequencies.keys + additions.keys).distinct().size <= MAX_RELATIONS)
        // New canonical terms must not silently shadow previously supervised aliases.
        additions.keys.forEach { key ->
            require(subjectAliases[key.first].let { it == null || it == key.first }) {
                "new canonical subject collides with an existing subject alias"
            }
            require(objectAliases[key.third].let { it == null || it == key.third }) {
                "new canonical object collides with an existing object alias"
            }
        }
        additions.forEach { (key, count) ->
            frequencies[key] = ((frequencies[key] ?: 0) + count).coerceAtMost(MAX_EXAMPLES)
            val previous = provenance[key]
            provenance[key] = previous?.copy(source = "TRAINING_DATA_MERGE")
                ?: RelationProvenance(key.first, key.second, key.third, "TRAINING_DATA", "ACCEPTED", emptyList(), emptyList())
        }
        return frequencies.size
    }

    /**
     * Extracts sentences around relation phrases learned from explicit triples.
     * Example: after learning relation "выполняет", "Процессор выполняет инструкции."
     * can yield (процессор, выполняет, инструкции). Unknown verbs are not guessed.
     */
    /**
     * Registers observed inflected/spelling variants for an existing canonical relation.
     * Variants are exact token sequences; no stemming or automatic morphology is guessed.
     */
    fun addRelationAliases(canonicalRelation: String, surfaceForms: List<String>): Int {
        val canonical = normalize(canonicalRelation)
        require(canonical.isNotBlank() && canonical.length <= MAX_TERM_CHARS)
        require(frequencies.keys.any { it.second == canonical }) {
            "canonical relation must exist in explicit training triples"
        }
        require(surfaceForms.isNotEmpty() && surfaceForms.size <= MAX_ALIASES_PER_CALL)
        val candidate = LinkedHashMap(relationAliases)
        surfaceForms.forEach { raw ->
            val surface = normalize(raw)
            require(surface.isNotBlank() && surface.length <= MAX_TERM_CHARS)
            require(surface.split(Regex("\\s+")).size <= MAX_RELATION_WORDS)
            require(surface !in reverseRelationPatterns) {
                "surface form is already registered for reverse word order"
            }
            val previous = candidate[surface]
            require(previous == null || previous == canonical) {
                "surface form is already assigned to another relation"
            }
            candidate[surface] = canonical
        }
        require(candidate.size <= MAX_RELATION_ALIASES)
        relationAliases.clear()
        relationAliases.putAll(candidate)
        return relationAliases.size
    }


    /**
     * Registers surface forms that explicitly use object-relation-subject order.
     * Example: "инструкции выполняет процессор" maps to
     * (процессор, выполняет, инструкции). This is not inferred automatically.
     */
    fun addReverseRelationPatterns(canonicalRelation: String, surfaceForms: List<String>): Int {
        val canonical = normalize(canonicalRelation)
        require(canonical.isNotBlank() && canonical.length <= MAX_TERM_CHARS)
        require(frequencies.keys.any { it.second == canonical }) {
            "canonical relation must exist in explicit training triples"
        }
        require(surfaceForms.isNotEmpty() && surfaceForms.size <= MAX_ALIASES_PER_CALL)
        val candidate = LinkedHashMap(reverseRelationPatterns)
        surfaceForms.forEach { raw ->
            val surface = normalize(raw)
            require(surface.isNotBlank() && surface.length <= MAX_TERM_CHARS)
            require(surface.split(Regex("\\s+")).size <= MAX_RELATION_WORDS)
            require(surface !in relationAliases) {
                "surface form is already registered as subject-relation-object order"
            }
            require(frequencies.keys.none { it.second == surface && it.second != canonical }) {
                "surface form collides with another canonical relation"
            }
            val previous = candidate[surface]
            require(previous == null || previous == canonical) {
                "surface form is already assigned to another relation"
            }
            candidate[surface] = canonical
        }
        require(candidate.size <= MAX_RELATION_ALIASES)
        reverseRelationPatterns.clear()
        reverseRelationPatterns.putAll(candidate)
        return reverseRelationPatterns.size
    }

    /**
     * Registers exact observed forms for a canonical subject already present in facts.
     * This is supervised lexical normalization, not automatic Russian morphology.
     */
    fun addSubjectAliases(canonicalSubject: String, surfaceForms: List<String>): Int =
        addTermAliases(canonicalSubject, surfaceForms, subjectAliases, isSubject = true)

    /**
     * Registers exact observed forms for a canonical object already present in facts.
     * This is supervised lexical normalization, not automatic Russian morphology.
     */
    fun addObjectAliases(canonicalObject: String, surfaceForms: List<String>): Int =
        addTermAliases(canonicalObject, surfaceForms, objectAliases, isSubject = false)

    private fun addTermAliases(
        canonicalTerm: String,
        surfaceForms: List<String>,
        target: LinkedHashMap<String, String>,
        isSubject: Boolean,
    ): Int {
        val canonical = normalize(canonicalTerm)
        require(canonical.isNotBlank() && canonical.length <= MAX_TERM_CHARS)
        require(frequencies.keys.any { key ->
            if (isSubject) key.first == canonical else key.third == canonical
        }) { "canonical term must exist in the corresponding role in explicit training triples" }
        require(surfaceForms.isNotEmpty() && surfaceForms.size <= MAX_ALIASES_PER_CALL)
        val candidate = LinkedHashMap(target)
        surfaceForms.forEach { raw ->
            val surface = normalize(raw)
            require(surface.isNotBlank() && surface.length <= MAX_TERM_CHARS)
            require(surface.split(Regex("\\s+")).size <= MAX_TERM_WORDS)
            require(frequencies.keys.none { key ->
                val existingCanonical = if (isSubject) key.first else key.third
                existingCanonical == surface && existingCanonical != canonical
            }) { "surface form is already an explicitly trained canonical term" }
            val previous = candidate[surface]
            require(previous == null || previous == canonical) {
                "surface form is already assigned to another canonical term"
            }
            candidate[surface] = canonical
        }
        require(candidate.size <= MAX_TERM_ALIASES)
        target.clear()
        target.putAll(candidate)
        return target.size
    }

    /**
     * Learns exact term forms from relation examples that have already been
     * accepted as valid observations. A form is registered only when one
     * canonical term in the same grammatical role has a unique, conservative
     * Russian inflection match. This does not invent or guess new facts.
     */
    /**
     * Records one independent observation batch. A form becomes active only
     * after two separate calls confirm the same unique canonical term. Conflicting
     * mappings permanently block automatic use until the fact table is retrained.
     */
    fun learnTermAliasesFromExamples(examples: List<RelationExample>): Int {
        require(examples.isNotEmpty() && examples.size <= MAX_EXAMPLES)
        val subjectTerms = frequencies.keys.map { it.first }.distinct()
        val objectTerms = frequencies.keys.map { it.third }.distinct()
        val subjectObserved = LinkedHashMap<String, Pair<String, String>>()
        val objectObserved = LinkedHashMap<String, Pair<String, String>>()
        examples.forEach { raw ->
            val example = normalizedKey(raw)
            if (frequencies.keys.none { it.second == example.second }) return@forEach
            val observationId = listOf(example.first, example.second, example.third).joinToString("|")
            inferUniqueInflection(example.first, subjectTerms)?.let {
                subjectObserved[example.first] = it to observationId
            }
            inferUniqueInflection(example.third, objectTerms)?.let {
                objectObserved[example.third] = it to observationId
            }
        }
        val before = subjectAliases.size + objectAliases.size
        observeAliasBatch(subjectObserved, subjectAliasEvidence, subjectAliases, blockedSubjectAliases, subjectTerms)
        observeAliasBatch(objectObserved, objectAliasEvidence, objectAliases, blockedObjectAliases, objectTerms)
        return (subjectAliases.size + objectAliases.size - before).coerceAtLeast(0)
    }

    private fun observeAliasBatch(
        observed: Map<String, Pair<String, String>>,
        evidence: MutableMap<String, AliasEvidence>,
        active: MutableMap<String, String>,
        blocked: MutableSet<String>,
        canonicalTerms: List<String>,
    ) {
        observed.forEach { (surface, observation) ->
            val canonical = observation.first
            val observationId = observation.second
            if (surface in blocked) return@forEach
            if (canonicalTerms.any { it == surface && it != canonical }) {
                blocked.add(surface)
                evidence.remove(surface)
                active.remove(surface)
                return@forEach
            }
            val previous = evidence[surface]
            if (previous != null && previous.canonical != canonical) {
                blocked.add(surface)
                evidence.remove(surface)
                active.remove(surface)
                return@forEach
            }
            val observations = (previous?.observations.orEmpty() + observationId).take(MAX_ALIAS_CONFIRMATIONS).toSet()
            evidence[surface] = AliasEvidence(canonical, observations)
            if (observations.size >= MIN_ALIAS_CONFIRMATIONS) {
                val existing = active[surface]
                if (existing == null || existing == canonical) active[surface] = canonical
                else {
                    active.remove(surface)
                    blocked.add(surface)
                    evidence.remove(surface)
                }
            }
        }
    }

    private fun writeAliasEvidence(
        output: DataOutputStream,
        evidence: Map<String, AliasEvidence>,
        blocked: Set<String>,
    ) {
        output.writeInt(evidence.size)
        evidence.toSortedMap().forEach { (surface, item) ->
            output.writeUTF(surface)
            output.writeUTF(item.canonical)
            output.writeInt(item.observations.size)
            item.observations.sorted().forEach { output.writeUTF(it) }
        }
        output.writeInt(blocked.size)
        blocked.toSortedSet().forEach { output.writeUTF(it) }
    }

    private fun readAliasEvidence(
        input: DataInputStream,
        canonicalTerms: Set<String>,
    ): Pair<LinkedHashMap<String, AliasEvidence>, LinkedHashSet<String>> {
        val evidence = LinkedHashMap<String, AliasEvidence>()
        val count = input.readInt()
        require(count in 0..MAX_TERM_ALIASES)
        repeat(count) {
            val surface = input.readUTF()
            val canonical = input.readUTF()
            val observationCount = input.readInt()
            require(surface.isNotBlank() && surface.length <= MAX_TERM_CHARS && canonical in canonicalTerms)
            require(observationCount in 1..MAX_ALIAS_CONFIRMATIONS)
            val observations = LinkedHashSet<String>()
            repeat(observationCount) {
                val observation = input.readUTF()
                require(observation.isNotBlank() && observation.length <= MAX_TERM_CHARS * 3 + 2)
                require(observations.add(observation))
            }
            require(evidence.put(surface, AliasEvidence(canonical, observations)) == null)
        }
        val blocked = LinkedHashSet<String>()
        val blockedCount = input.readInt()
        require(blockedCount in 0..MAX_TERM_ALIASES)
        repeat(blockedCount) {
            val surface = input.readUTF()
            require(surface.isNotBlank() && surface.length <= MAX_TERM_CHARS && surface !in evidence && blocked.add(surface))
        }
        return evidence to blocked
    }

    private fun validateLearnedAliases(
        additions: Map<String, String>,
        existing: Map<String, String>,
        canonicalTerms: List<String>,
    ) {
        additions.forEach { (surface, canonical) ->
            require(canonical in canonicalTerms)
            require(canonicalTerms.none { it == surface && it != canonical }) {
                "observed form collides with another canonical term"
            }
            require(existing[surface].let { it == null || it == canonical }) {
                "observed form is already assigned to another term"
            }
        }
    }

    /** Conservative suffix rules; return a result only for one unique canonical term. */
    private fun inferUniqueInflection(surface: String, canonicalTerms: List<String>): String? {
        val candidates = canonicalTerms.filter { canonical ->
            canonical != surface && isConservativeInflection(surface, canonical)
        }.distinct()
        return candidates.singleOrNull()
    }

    private fun isConservativeInflection(surface: String, canonical: String): Boolean {
        val observed = surface.substringAfterLast(' ')
        val lemma = canonical.substringAfterLast(' ')
        if (observed.length <= 2 || lemma.length <= 2) return false
        val candidates = when {
            lemma.endsWith("а") -> {
                val stem = lemma.dropLast(1)
                listOf("ы", "е", "у", "ой", "ам", "ами").map { stem + it }
            }
            lemma.endsWith("я") -> {
                val stem = lemma.dropLast(1)
                listOf("и", "е", "ю", "ей", "ям", "ями").map { stem + it }
            }
            lemma.endsWith("о") -> {
                val stem = lemma.dropLast(1)
                listOf("а", "у", "ом", "е", "ам", "ами").map { stem + it }
            }
            lemma.endsWith("е") -> {
                val stem = lemma.dropLast(1)
                listOf("я", "ю", "ем", "и", "ям", "ями").map { stem + it }
            }
            lemma.endsWith("ь") -> emptyList()
            lemma.last().isLetter() -> listOf("а", "у", "ом", "ем", "е", "ы", "и", "ов", "ам", "ами").map { lemma + it }
            else -> emptyList()
        }
        return observed in candidates &&
            surface.substringBeforeLast(' ', "") == canonical.substringBeforeLast(' ', "")
    }

    /**
     * Proposes a relation phrase found between exactly two distinct known entities.
     * This is lexical candidate discovery, not syntactic understanding: the exact
     * source sentence is returned and no proposal is added to the knowledge table.
     */
    fun discoverRelationCandidates(text: String): List<DiscoveredRelationCandidate> {
        require(text.isNotBlank() && text.length <= MAX_TEXT_CHARS)
        val entities = LinkedHashMap<String, String>()
        frequencies.keys.forEach { key ->
            entities[key.first] = key.first
            entities[key.third] = key.third
        }
        subjectAliases.forEach { (surface, canonical) ->
            if (entities[surface] == null || entities[surface] == canonical) entities[surface] = canonical
            else entities.remove(surface)
        }
        objectAliases.forEach { (surface, canonical) ->
            if (entities[surface] == null || entities[surface] == canonical) entities[surface] = canonical
            else entities.remove(surface)
        }
        if (entities.size < 2) return emptyList()

        val evidence = LinkedHashMap<Triple<String, String, String>, LinkedHashSet<String>>()
        text.split(SENTENCE_BOUNDARY).take(MAX_SENTENCES).forEach { raw ->
            val sentence = normalize(raw).trim()
            if (sentence.isBlank()) return@forEach
            val mentions = entities.entries.flatMap { (surface, canonical) ->
                Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(surface) + "(?![\\p{L}\\p{N}])")
                    .findAll(sentence).map { Triple(canonical, it.range, surface) }.toList()
            }.distinctBy { Triple(it.first, it.second.first, it.second.last) }
                .sortedBy { it.second.first }
            if (mentions.size != 2 || mentions[0].first == mentions[1].first) return@forEach
            val left = mentions[0]
            val right = mentions[1]
            if (left.second.last >= right.second.first) return@forEach
            val relation = cleanTerm(sentence.substring(left.second.last + 1, right.second.first))
            if (!isUsableTerm(relation) || relation.split(Regex("\\s+")).size > MAX_RELATION_WORDS) return@forEach
            val key = Triple(left.first, relation, right.first)
            evidence.getOrPut(key) { LinkedHashSet() }.add(sentence)
        }
        return evidence.entries.map { (key, sentences) ->
            val (subject, relation, objectValue) = key
            val existingObjects = frequencies.keys.asSequence()
                .filter { it.first == subject && it.second == relation }
                .map { it.third }.distinct().sorted().toList()
            val competingObjects = evidence.keys.asSequence()
                .filter { it.first == subject && it.second == relation && it.third != objectValue }
                .map { it.third }.toSet()
            val conflicts = (existingObjects.filter { it != objectValue } + competingObjects)
                .distinct().sorted()
            DiscoveredRelationCandidate(
                subject = subject,
                relation = relation,
                objectValue = objectValue,
                evidenceSentence = sentences.first(),
                existingObjects = existingObjects,
                alreadyKnown = objectValue in existingObjects,
                evidenceSentences = sentences.toList().take(MAX_DISCOVERY_EVIDENCE_SENTENCES),
                conflictingObjects = conflicts,
            )
        }.sortedWith(compareByDescending<DiscoveredRelationCandidate> { it.supportCount }
            .thenBy { it.subject }.thenBy { it.relation }.thenBy { it.objectValue })
            .take(MAX_EXTRACTED_EXAMPLES)
    }

    /** Adds a candidate only after two distinct observations and no detected conflict. */
    fun confirmDiscoveredRelation(candidate: DiscoveredRelationCandidate): Boolean {
        require(candidate.evidenceSentences.isNotEmpty())
        require(candidate.evidenceSentences.size <= MAX_DISCOVERY_EVIDENCE_SENTENCES)
        require(candidate.evidenceSentences.all { it.isNotBlank() && it.length <= MAX_TERM_CHARS * MAX_TERM_WORDS })
        val subject = normalize(candidate.subject)
        val relation = normalize(candidate.relation)
        val objectValue = normalize(candidate.objectValue)
        val key = normalizedKey(RelationExample(subject, relation, objectValue))
        val independentEvidence = candidate.evidenceSentences.map(::normalize).distinct()
        require(independentEvidence.size >= MIN_DISCOVERY_EVIDENCE) {
            "candidate needs independent sentence evidence"
        }
        // Re-check the exact ordered entity pair and intervening phrase in every
        // supplied sentence. This avoids reparsing a joined string that can alter
        // sentence boundaries while still validating the candidate's provenance.
        val subjectPattern = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(subject) + "(?![\\p{L}\\p{N}])")
        val objectPattern = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(objectValue) + "(?![\\p{L}\\p{N}])")
        require(independentEvidence.all { sentence ->
            val normalizedSentence = normalize(sentence)
            val left = subjectPattern.find(normalizedSentence)
            val right = objectPattern.find(normalizedSentence)
            left != null && right != null && left.range.last < right.range.first &&
                cleanTerm(normalizedSentence.substring(left.range.last + 1, right.range.first)) == relation
        }) { "candidate evidence does not support the same ordered relation" }
        val existingObjects = frequencies.keys.filter { it.first == subject && it.second == relation }
            .map { it.third }.distinct()
        require(existingObjects.none { it != objectValue } && !candidate.alreadyKnown) {
            "candidate lacks independent evidence or has conflicting facts"
        }
        if (frequencies.containsKey(key)) return false
        require(frequencies.size < MAX_RELATIONS) { "relation table is full" }
        frequencies[key] = independentEvidence.size.coerceAtMost(MAX_EXAMPLES)
        provenance[key] = RelationProvenance(subject, relation, objectValue,
            "DISCOVERED_FROM_TEXT", "CONFIRMED", independentEvidence.take(MAX_DISCOVERY_EVIDENCE_SENTENCES), emptyList())
        return true
    }

    fun recordRejectedDiscovery(candidate: DiscoveredRelationCandidate, reason: String): Boolean {
        require(reason.isNotBlank() && reason.length <= MAX_PROVENANCE_TEXT_CHARS - 10)
        require(candidate.evidenceSentences.size <= MAX_DISCOVERY_EVIDENCE_SENTENCES)
        require(candidate.evidenceSentences.all { it.length <= MAX_PROVENANCE_TEXT_CHARS })
        val entry = RelationProvenance(normalize(candidate.subject), normalize(candidate.relation), normalize(candidate.objectValue),
            "DISCOVERED_FROM_TEXT", "REJECTED: $reason", candidate.evidenceSentences.map(::normalize).distinct(),
            candidate.conflictingObjects.map(::normalize).distinct().take(MAX_PROVENANCE_ITEMS))
        if (rejectedDiscoveryHistory.contains(entry)) return false
        require(rejectedDiscoveryHistory.size < MAX_REJECTED_HISTORY)
        rejectedDiscoveryHistory.add(entry)
        return true
    }

    fun provenanceFor(subject: String, relation: String, objectValue: String): RelationProvenance? =
        provenance[normalizedKey(RelationExample(subject, relation, objectValue))]

    fun rejectedDiscoveryRecords(): List<RelationProvenance> = rejectedDiscoveryHistory.toList()

    /**
     * Extracts the same supervised relation patterns while preserving a narrow,
     * explicit negation signal immediately before the matched relation phrase.
     * This is lexical polarity detection, not general negation or scope parsing.
     */
    fun extractWithPolarityFromText(text: String): List<PolarityRelationExample> {
        val relations = extractFromText(text)
        if (relations.isEmpty()) return emptyList()
        val sentences = text.split(SENTENCE_BOUNDARY).take(MAX_SENTENCES).map(::normalize)
        return relations.mapNotNull { relation ->
            val candidates = sentences.filter { sentence ->
                sentence.contains(relation.subject) && sentence.contains(relation.objectValue)
            }
            val sentence = candidates.singleOrNull() ?: return@mapNotNull null
            val surfaces = (listOf(relation.relation) + relationAliases.filterValues {
                it == relation.relation
            }.keys + reverseRelationPatterns.filterValues { it == relation.relation }.keys)
                .distinct().sortedByDescending { it.length }
            val match = surfaces.mapNotNull { surface ->
                Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(surface) + "(?![\\p{L}\\p{N}])")
                    .find(sentence)
            }.minByOrNull { it.range.first } ?: return@mapNotNull null
            val prefix = sentence.substring(0, match.range.first)
            val denied = Regex("(?:^|\\s)(?:не|not|never)\\s+$", RegexOption.IGNORE_CASE)
                .containsMatchIn(prefix)
            PolarityRelationExample(relation.subject, relation.relation, relation.objectValue, denied)
        }.distinct()
    }

    fun extractFromText(text: String): List<RelationExample> {
        require(text.isNotBlank() && text.length <= MAX_TEXT_CHARS)
        // A surface explicitly assigned to reverse order is excluded from forward
        // matching; the same phrase cannot safely encode both directions without
        // additional syntactic evidence.
        val forwardSurfaces = (frequencies.keys.map { it.second } + relationAliases.keys)
            .filter { it !in reverseRelationPatterns }
            .distinct().sortedByDescending { it.length }
        val reverseSurfaces = reverseRelationPatterns.keys.sortedByDescending { it.length }
        if (forwardSurfaces.isEmpty() && reverseSurfaces.isEmpty()) return emptyList()
        // Keep repeated observations from separate sentences; deduplicate only
        // within each individual sentence so support counts remain meaningful.
        val results = ArrayList<RelationExample>()
        // A null role marks ambiguity and prevents older entities from being guessed.
        val antecedentHistory = ArrayList<Pair<String?, String?>>()
        text.split(SENTENCE_BOUNDARY).take(MAX_SENTENCES).forEach { rawSentence ->
            val sentence = normalize(rawSentence).trim()
            if (sentence.isBlank()) {
                antecedentHistory.clear()
                return@forEach
            }
            val previousSentenceSubject = uniqueAntecedent(antecedentHistory, isSubject = true)
            val previousSentenceObject = uniqueAntecedent(antecedentHistory, isSubject = false)
            val sentenceResults = LinkedHashSet<RelationExample>()
            val matches = buildList {
                forwardSurfaces.forEach { surface ->
                    val pattern = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(surface) + "(?![\\p{L}\\p{N}])")
                    pattern.findAll(sentence).forEach { add(Triple(relationAliases[surface] ?: surface, it, false)) }
                }
                reverseSurfaces.forEach { surface ->
                    val pattern = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(surface) + "(?![\\p{L}\\p{N}])")
                    pattern.findAll(sentence).forEach { add(Triple(reverseRelationPatterns.getValue(surface), it, true)) }
                }
            }.sortedBy { it.second.range.first }
            when (matches.size) {
                1 -> {
                    val (relation, match, reversed) = matches.single()
                    extractFromClause(sentence, relation, match, reversed, previousSentenceSubject, previousSentenceObject)?.let(sentenceResults::add)
                }
                2 -> {
                    val first = matches[0]
                    val second = matches[1]
                    if (first.second.range.first >= second.second.range.first) {
                        antecedentHistory.clear()
                        
                        return@forEach
                    }
                    val between = sentence.substring(first.second.range.last + 1, second.second.range.first)
                    val connector = CLAUSE_CONNECTOR.findAll(between).toList()
                    // Split only when one explicit coordinator separates two known predicates.
                    if (connector.size != 1) {
                        antecedentHistory.clear()
                        
                        return@forEach
                    }
                    val connectorText = connector.single().value.trim()
                    val splitAt = first.second.range.last + 1 + connector.single().range.first
                    val firstClause = sentence.substring(0, splitAt).trim()
                    val secondClause = sentence.substring(splitAt + connector.single().value.length).trim()
                    val firstMatch = first.second
                    val secondMatch = second.second
                    val firstLocal = firstClause.indexOf(sentence.substring(firstMatch.range.first, firstMatch.range.last + 1))
                    val secondLocal = secondClause.indexOf(sentence.substring(secondMatch.range.first, secondMatch.range.last + 1))
                    if (firstLocal < 0 || secondLocal < 0) {
                        antecedentHistory.clear()
                        return@forEach
                    }
                    val firstClauseMatch = Regex.escape(sentence.substring(firstMatch.range.first, firstMatch.range.last + 1))
                        .let { Regex(it).find(firstClause) ?: run {
                            antecedentHistory.clear()
                            return@forEach
                        } }
                    val secondClauseMatch = Regex.escape(sentence.substring(secondMatch.range.first, secondMatch.range.last + 1))
                        .let { Regex(it).find(secondClause) ?: run {
                            antecedentHistory.clear()
                            return@forEach
                        } }
                    val secondSubjectPart = cleanTerm(secondClause.substring(0, secondClauseMatch.range.first))
                    // Both clauses have independently recognized predicates. An explicit
                    // known subject in the second clause makes the split safer, not ambiguous.
                    val firstResult = extractFromClause(
                        firstClause, first.first, firstClauseMatch, first.third,
                        previousSentenceSubject, previousSentenceObject,
                    )
                    firstResult?.let(sentenceResults::add)
                    extractFromClause(
                        secondClause, second.first, secondClauseMatch, second.third,
                        previousSentenceSubject, previousSentenceObject,
                        inheritedSubject = if (secondSubjectPart.isBlank()) firstResult?.subject else null,
                    )?.let(sentenceResults::add)
                }
                else -> Unit
            }
            results.addAll(sentenceResults)
            // Preserve a short role-specific history. Ambiguity is a null marker.
            if (sentenceResults.isEmpty()) {
                antecedentHistory.clear()
            } else {
                antecedentHistory.add(
                    sentenceResults.map { it.subject }.distinct().singleOrNull() to
                        sentenceResults.map { it.objectValue }.distinct().singleOrNull(),
                )
                while (antecedentHistory.size > MAX_ANTECEDENT_SENTENCES) {
                    antecedentHistory.removeAt(0)
                }
            }
        }
        return results.take(MAX_EXTRACTED_EXAMPLES)
    }

    /**
     * Compares proposals against stored subject/relation pairs. Different objects
     * are surfaced as conflicts; no existing fact is silently overwritten.
     */
    fun checkContradictions(
        proposals: List<RelationExample>,
        exclusiveRelations: Set<String> = emptySet(),
    ): List<RelationConflict> {
        require(proposals.size <= MAX_EXTRACTED_EXAMPLES)
        val exclusive = exclusiveRelations.map(::normalize).toSet()
        val normalized = proposals.map(::normalizedKey)
        val groups = normalized.groupBy { it.first to it.second }
        return groups.mapNotNull { (key, proposed) ->
            // Multiple objects are normal for many relations ("stores files and photos").
            // Only caller-designated single-valued relations can conflict by value.
            if (key.second !in exclusive) return@mapNotNull null
            val existingObjects = frequencies.keys.asSequence()
                .filter { it.first == key.first && it.second == key.second && provenance[it]?.reviewStatus != "SUPERSEDED" }
                .map { it.third }.distinct().toList()
            val proposedObjects = proposed.map { it.third }.distinct()
            val allObjects = (existingObjects + proposedObjects).distinct()
            if (allObjects.size > 1) {
                RelationConflict(key.first, key.second, existingObjects, proposedObjects)
            } else null
        }
    }

    /**
     * Extracts text and adds only triples that do not conflict with existing
     * knowledge or another proposal in the same batch. Conflicts are returned
     * for review and never automatically overwrite prior entries.
     */
    fun learnFromText(
        text: String,
        exclusiveRelations: Set<String> = emptySet(),
    ): ExtractionReport {
        val extracted = extractFromText(text)
        val conflicts = checkContradictions(extracted, exclusiveRelations)
        val conflictKeys = conflicts.map { it.subject to it.relation }.toSet()
        val accepted = extracted.filter { example ->
            val key = normalizedKey(example)
            (key.first to key.second) !in conflictKeys
        }
        accepted.forEach { example ->
            val key = normalizedKey(example)
            frequencies[key] = ((frequencies[key] ?: 0) + 1).coerceAtMost(MAX_EXAMPLES)
            val previous = provenance[key]
            provenance[key] = previous?.copy(source = "TEXT_OBSERVATION", decision = "ACCEPTED")
                ?: RelationProvenance(key.first, key.second, key.third, "TEXT_OBSERVATION", "ACCEPTED", emptyList(), emptyList())
        }
        return ExtractionReport(
            extracted = extracted,
            accepted = accepted,
            conflicts = conflicts,
            rejectedSentenceCount = (text.split(SENTENCE_BOUNDARY).count { it.isNotBlank() } - extracted.size)
                .coerceAtLeast(0),
        )
    }

    /**
     * Marks stored facts as disputed when fresh evidence proposes a different value
     * for a caller-declared single-valued relation. No fact is deleted or replaced.
     */
    fun reviewStoredRelations(
        proposals: List<RelationExample>,
        exclusiveRelations: Set<String>,
    ): List<RelationConflict> {
        val conflicts = checkContradictions(proposals, exclusiveRelations)
        conflicts.forEach { conflict ->
            conflict.existingObjects.forEach { oldObject ->
                val key = Triple(conflict.subject, conflict.relation, oldObject)
                val old = provenance[key] ?: RelationProvenance(
                    key.first, key.second, key.third, "UNKNOWN_SOURCE", "ACCEPTED", emptyList(), emptyList(),
                )
                provenance[key] = old.copy(
                    decision = "CONFLICTING_EVIDENCE",
                    conflictingObjects = (old.conflictingObjects + conflict.proposedObjects).distinct().take(MAX_PROVENANCE_ITEMS),
                    reviewStatus = "DISPUTED",
                )
            }
        }
        return conflicts
    }

    /** Resolves a dispute explicitly; prior facts remain in the audit history. */
    fun resolveRelationReview(
        subject: String,
        relation: String,
        selectedObject: String,
        reason: String,
    ): Boolean {
        require(reason.isNotBlank() && reason.length <= MAX_PROVENANCE_TEXT_CHARS - 32)
        val normalizedSubject = normalize(subject)
        val normalizedRelation = normalize(relation)
        val selected = normalize(selectedObject)
        val matches = frequencies.keys.filter { it.first == normalizedSubject && it.second == normalizedRelation }
        require(matches.isNotEmpty() && matches.any { it.third == selected })
        matches.forEach { key ->
            val previous = provenance[key] ?: RelationProvenance(
                key.first, key.second, key.third, "UNKNOWN_SOURCE", "ACCEPTED", emptyList(), emptyList(),
            )
            provenance[key] = if (key.third == selected) previous.copy(
                decision = "REVIEW_CONFIRMED: $reason", reviewStatus = "CONFIRMED",
            ) else previous.copy(
                decision = "SUPERSEDED: $selected; $reason", reviewStatus = "SUPERSEDED",
            )
        }
        return true
    }

    fun relationConfidence(subject: String, relation: String, objectValue: String): Double? {
        val key = normalizedKey(RelationExample(subject, relation, objectValue))
        val support = frequencies[key] ?: return null
        val record = provenance[key]
        if (record?.reviewStatus == "DISPUTED" || record?.reviewStatus == "SUPERSEDED") return 0.0
        val evidenceCount = record?.evidenceSentences?.distinct()?.size ?: 0
        val reviewAdjustment = if (record?.reviewStatus == "CONFIRMED") 0.1 else 0.0
        // Heuristic evidence score, not a calibrated probability of truth.
        return (0.25 + 0.1 * (support - 1).coerceAtMost(5) + 0.05 * evidenceCount.coerceAtMost(5) + reviewAdjustment)
            .coerceIn(0.0, 0.9)
    }

    /** Returns the bounded explicit relation table, including observed support counts. */
    fun allRelations(): List<LearnedRelation> = frequencies.entries
        .filter { provenance[it.key]?.reviewStatus != "SUPERSEDED" }
        .sortedWith(compareBy<Map.Entry<Triple<String, String, String>, Int>>(
            { it.key.first }, { it.key.second }, { it.key.third },
        ))
        .map { (key, support) -> LearnedRelation(key.first, key.second, key.third, support) }

    /** Exact normalized subject/relation lookup; returns only explicitly trained triples. */
    fun find(subject: String, relation: String? = null, limit: Int = DEFAULT_LIMIT): List<LearnedRelation> {
        require(limit in 1..MAX_LIMIT)
        val normalizedSubject = normalize(subject)
        require(normalizedSubject.isNotBlank() && normalizedSubject.length <= MAX_TERM_CHARS)
        val normalizedRelation = relation?.let(::normalize)
        if (normalizedRelation != null) {
            require(normalizedRelation.isNotBlank() && normalizedRelation.length <= MAX_TERM_CHARS)
        }
        return frequencies.entries.asSequence()
            .filter { (key, _) -> key.first == normalizedSubject &&
                (normalizedRelation == null || key.second == normalizedRelation) &&
                provenance[key]?.reviewStatus != "SUPERSEDED" }
            .sortedWith(compareByDescending<Map.Entry<Triple<String, String, String>, Int>> { it.value }
                .thenBy { it.key.second }.thenBy { it.key.third })
            .take(limit)
            .map { (key, support) -> LearnedRelation(key.first, key.second, key.third, support) }
            .toList()
    }

    /** Exports bounded explicit relations for durable model storage. */
    fun exportSnapshot(): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(SNAPSHOT_MAGIC_V7)
            output.writeInt(frequencies.size)
            frequencies.toSortedMap(compareBy<Triple<String, String, String>>({ it.first }, { it.second }, { it.third }))
                .forEach { (key, support) ->
                    output.writeUTF(key.first)
                    output.writeUTF(key.second)
                    output.writeUTF(key.third)
                    output.writeInt(support)
                }
            output.writeInt(relationAliases.size)
            relationAliases.toSortedMap().forEach { (surface, canonical) ->
                output.writeUTF(surface)
                output.writeUTF(canonical)
            }
            output.writeInt(reverseRelationPatterns.size)
            reverseRelationPatterns.toSortedMap().forEach { (surface, canonical) ->
                output.writeUTF(surface)
                output.writeUTF(canonical)
            }
            writeTermAliases(output, subjectAliases)
            writeTermAliases(output, objectAliases)
            writeAliasEvidence(output, subjectAliasEvidence, blockedSubjectAliases)
            writeAliasEvidence(output, objectAliasEvidence, blockedObjectAliases)
            output.writeInt(provenance.size)
            provenance.values.forEach { writeProvenance(output, it) }
            output.writeInt(rejectedDiscoveryHistory.size)
            rejectedDiscoveryHistory.forEach { writeProvenance(output, it) }
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())
    }

    /** Validates the complete snapshot before replacing current state. */
    fun restoreSnapshot(encoded: String) {
        require(encoded.isNotBlank() && encoded.length <= MAX_SNAPSHOT_CHARS)
        val decoded = Base64.getUrlDecoder().decode(encoded)
        val candidate = LinkedHashMap<Triple<String, String, String>, Int>()
        DataInputStream(ByteArrayInputStream(decoded)).use { input ->
            val magic = input.readInt()
            require(magic == SNAPSHOT_MAGIC_V7) { "Unsupported relation snapshot version; reset or re-import using the current format" }
            val count = input.readInt()
            require(count in 0..MAX_RELATIONS)
            repeat(count) {
                val subject = input.readUTF()
                val relation = input.readUTF()
                val objectValue = input.readUTF()
                val support = input.readInt()
                require(subject.isNotBlank() && relation.isNotBlank() && objectValue.isNotBlank())
                require(subject.length <= MAX_TERM_CHARS && relation.length <= MAX_TERM_CHARS &&
                    objectValue.length <= MAX_TERM_CHARS && support in 1..MAX_EXAMPLES)
                require(candidate.put(Triple(subject, relation, objectValue), support) == null)
            }
            val aliases = LinkedHashMap<String, String>()
            run {
                val aliasCount = input.readInt()
                require(aliasCount in 0..MAX_RELATION_ALIASES)
                repeat(aliasCount) {
                    val surface = input.readUTF()
                    val canonical = input.readUTF()
                    require(surface.isNotBlank() && canonical.isNotBlank())
                    require(surface.length <= MAX_TERM_CHARS && canonical.length <= MAX_TERM_CHARS)
                    require(surface.split(Regex("\\s+")).size <= MAX_RELATION_WORDS)
                    require(candidate.keys.any { it.second == canonical })
                    require(aliases.put(surface, canonical) == null)
                }
            }
            val reversePatterns = LinkedHashMap<String, String>()
            run {
                val reverseCount = input.readInt()
                require(reverseCount in 0..MAX_RELATION_ALIASES)
                repeat(reverseCount) {
                    val surface = input.readUTF()
                    val canonical = input.readUTF()
                    require(surface.isNotBlank() && canonical.isNotBlank())
                    require(surface.length <= MAX_TERM_CHARS && canonical.length <= MAX_TERM_CHARS)
                    require(surface.split(Regex("\\s+")).size <= MAX_RELATION_WORDS)
                    require(candidate.keys.any { it.second == canonical })
                    require(surface !in aliases)
                    require(candidate.keys.none { it.second == surface && it.second != canonical })
                    require(reversePatterns.put(surface, canonical) == null)
                }
            }
            val restoredSubjects = readTermAliases(input, candidate, isSubject = true)
            val restoredObjects = readTermAliases(input, candidate, isSubject = false)
            val subjectEvidenceState = readAliasEvidence(input, candidate.keys.map { it.first }.toSet())
            val objectEvidenceState = readAliasEvidence(input, candidate.keys.map { it.third }.toSet())
            val restoredProvenance = LinkedHashMap<Triple<String, String, String>, RelationProvenance>()
            val restoredRejected = ArrayList<RelationProvenance>()
            run {
                val provenanceCount = input.readInt()
                require(provenanceCount in 0..MAX_RELATIONS)
                repeat(provenanceCount) {
                    val record = readProvenance(input)
                    val key = Triple(record.subject, record.relation, record.objectValue)
                    require(key in candidate && restoredProvenance.put(key, record) == null)
                }
                val rejectedCount = input.readInt()
                require(rejectedCount in 0..MAX_REJECTED_HISTORY)
                repeat(rejectedCount) { restoredRejected.add(readProvenance(input)) }
            }
            require(restoredProvenance.keys == candidate.keys)
            require(input.available() == 0)
            frequencies.clear()
            frequencies.putAll(candidate)
            provenance.clear()
            provenance.putAll(restoredProvenance)
            rejectedDiscoveryHistory.clear()
            rejectedDiscoveryHistory.addAll(restoredRejected)
            relationAliases.clear()
            relationAliases.putAll(aliases)
            reverseRelationPatterns.clear()
            reverseRelationPatterns.putAll(reversePatterns)
            subjectAliases.clear()
            subjectAliases.putAll(restoredSubjects)
            objectAliases.clear()
            objectAliases.putAll(restoredObjects)
            subjectAliasEvidence.clear()
            subjectAliasEvidence.putAll(subjectEvidenceState.first)
            objectAliasEvidence.clear()
            objectAliasEvidence.putAll(objectEvidenceState.first)
            blockedSubjectAliases.clear()
            blockedSubjectAliases.addAll(subjectEvidenceState.second)
            blockedObjectAliases.clear()
            blockedObjectAliases.addAll(objectEvidenceState.second)
            subjectAliasEvidence.filterValues { it.confirmations >= MIN_ALIAS_CONFIRMATIONS }
                .forEach { (surface, item) -> if (surface !in blockedSubjectAliases) subjectAliases.putIfAbsent(surface, item.canonical) }
            objectAliasEvidence.filterValues { it.confirmations >= MIN_ALIAS_CONFIRMATIONS }
                .forEach { (surface, item) -> if (surface !in blockedObjectAliases) objectAliases.putIfAbsent(surface, item.canonical) }
            return@use
        }
    }

    private fun writeTermAliases(output: DataOutputStream, aliases: Map<String, String>) {
        output.writeInt(aliases.size)
        aliases.toSortedMap().forEach { (surface, canonical) ->
            output.writeUTF(surface)
            output.writeUTF(canonical)
        }
    }

    private fun readTermAliases(
        input: DataInputStream,
        candidate: Map<Triple<String, String, String>, Int>,
        isSubject: Boolean,
    ): LinkedHashMap<String, String> {
        val count = input.readInt()
        require(count in 0..MAX_TERM_ALIASES)
        val aliases = LinkedHashMap<String, String>()
        repeat(count) {
            val surface = input.readUTF()
            val canonical = input.readUTF()
            require(surface.isNotBlank() && canonical.isNotBlank())
            require(surface.length <= MAX_TERM_CHARS && canonical.length <= MAX_TERM_CHARS)
            require(surface.split(Regex("\\s+")).size <= MAX_TERM_WORDS)
            require(candidate.keys.any { key ->
                if (isSubject) key.first == canonical else key.third == canonical
            })
            require(candidate.keys.none { key ->
                val existingCanonical = if (isSubject) key.first else key.third
                existingCanonical == surface && existingCanonical != canonical
            })
            require(aliases.put(surface, canonical) == null)
        }
        return aliases
    }

    private fun extractFromClause(
        sentence: String,
        relation: String,
        match: MatchResult,
        reversed: Boolean,
        previousSentenceSubject: String? = null,
        previousSentenceObject: String? = null,
        inheritedSubject: String? = null,
    ): RelationExample? {
        val left = cleanTerm(sentence.substring(0, match.range.first))
        val right = cleanTerm(sentence.substring(match.range.last + 1))
        val subjectPart = if (reversed) right else left
        val objectPart = if (reversed) left else right

        // A forward relation phrase must not silently reverse known entity roles.
        // Object-only on the left and subject-only on the right is reverse order;
        // it is accepted only through an explicitly supervised reverse pattern.
        if (!reversed) {
            val leftIsSubject = resolveKnownTerm(subjectPart, isSubject = true)
            val leftIsObject = resolveKnownTerm(subjectPart, isSubject = false)
            val rightIsSubject = resolveKnownTerm(objectPart, isSubject = true)
            val rightIsObject = resolveKnownTerm(objectPart, isSubject = false)
            if (leftIsSubject == null && leftIsObject != null &&
                rightIsSubject != null && rightIsObject == null
            ) return null
        }

        val subject = if (subjectPart.isBlank() && inheritedSubject != null) {
            inheritedSubject
        } else if (subjectPart in ANAPHORIC_SUBJECT_PRONOUNS) {
            val antecedent = previousSentenceSubject ?: return null
            if (!isSubjectPronounCompatible(subjectPart, antecedent)) return null
            // A subject pronoun is ambiguous when the previous sentence also
            // contains a different, grammatically compatible object antecedent.
            val competingObject = previousSentenceObject
            if (competingObject != null && competingObject != antecedent &&
                isSubjectPronounCompatible(subjectPart, competingObject)
            ) return null
            antecedent
        } else resolveKnownTerm(subjectPart, isSubject = true) ?: run {
            if (containsKnownTerm(subjectPart, isSubject = true) ||
                inferUniqueInflection(subjectPart, frequencies.keys.map { it.first }.distinct()) != null
            ) return null
            subjectAliases[subjectPart] ?: subjectPart
        }
        val objectValue = if (objectPart in ANAPHORIC_OBJECT_PRONOUNS) {
            val antecedent = previousSentenceObject ?: return null
            if (!isObjectPronounCompatible(objectPart, antecedent)) return null
            antecedent
        } else resolveKnownTerm(objectPart, isSubject = false) ?: run {
            if (containsKnownTerm(objectPart, isSubject = false) ||
                inferUniqueInflection(objectPart, frequencies.keys.map { it.third }.distinct()) != null
            ) return null
            objectAliases[objectPart] ?: objectPart
        }
        return if (isUsableTerm(subject) && isUsableTerm(objectValue)) {
            RelationExample(subject, relation, objectValue)
        } else null
    }

    private enum class GrammaticalGender { MASCULINE, FEMININE, NEUTER }
    private enum class GrammaticalNumber { SINGULAR, PLURAL }

    /** Infer only high-confidence noun endings; ambiguous forms such as -ь are rejected. */
    private fun inferGrammaticalProfile(entity: String): Pair<GrammaticalGender, GrammaticalNumber>? {
        val head = entity.trim().substringAfterLast(' ').lowercase(Locale.ROOT)
        if (head.isBlank()) return null
        // A small explicit lexicon covers common feminine nouns ending in -ь;
        // the general -ь ending remains ambiguous and is not guessed.
        if (head in FEMININE_SOFT_SIGN_NOUNS) {
            return GrammaticalGender.FEMININE to GrammaticalNumber.SINGULAR
        }
        if (head.endsWith("ы") || head.endsWith("и")) {
            return GrammaticalGender.FEMININE to GrammaticalNumber.PLURAL
        }
        if (head.endsWith("а") || head.endsWith("я")) {
            return GrammaticalGender.FEMININE to GrammaticalNumber.SINGULAR
        }
        if (head.endsWith("о") || head.endsWith("е")) {
            return GrammaticalGender.NEUTER to GrammaticalNumber.SINGULAR
        }
        if (head.last().isLetter() && head.last() !in "ьъ") {
            return GrammaticalGender.MASCULINE to GrammaticalNumber.SINGULAR
        }
        return null
    }

    private fun isSubjectPronounCompatible(pronoun: String, antecedent: String): Boolean {
        val profile = inferGrammaticalProfile(antecedent) ?: return false
        val expected = when (pronoun) {
            "он", "этот" -> GrammaticalGender.MASCULINE to GrammaticalNumber.SINGULAR
            "она", "эта" -> GrammaticalGender.FEMININE to GrammaticalNumber.SINGULAR
            "оно", "это" -> GrammaticalGender.NEUTER to GrammaticalNumber.SINGULAR
            "они", "эти" -> return profile.second == GrammaticalNumber.PLURAL
            else -> return false
        }
        return profile == expected
    }

    /**
     * Object pronouns are accepted only in object position and only when their
     * gender/number/case form is compatible with a confidently profiled antecedent.
     * Ambiguous genitive/possessive forms are deliberately conservative.
     */
    private fun isObjectPronounCompatible(pronoun: String, antecedent: String): Boolean {
        val profile = inferGrammaticalProfile(antecedent) ?: return false
        val gender = profile.first
        val number = profile.second
        return when (pronoun) {
            "его", "него", "ему", "нему" ->
                number == GrammaticalNumber.SINGULAR &&
                    gender in setOf(GrammaticalGender.MASCULINE, GrammaticalGender.NEUTER)
            "ее", "неё", "нее", "ей", "ней" ->
                number == GrammaticalNumber.SINGULAR && gender == GrammaticalGender.FEMININE
            "их", "них", "ими", "ними" -> number == GrammaticalNumber.PLURAL
            "им" -> number == GrammaticalNumber.PLURAL
            else -> false
        }
    }

    private fun uniqueAntecedent(
        history: List<Pair<String?, String?>>,
        isSubject: Boolean,
    ): String? {
        if (history.isEmpty()) return null
        val candidates = history.map { if (isSubject) it.first else it.second }
        if (candidates.any { it == null }) return null
        return candidates.filterNotNull().distinct().singleOrNull()
    }

    /**
     * Finds a uniquely known canonical term inside a clause side, allowing
     * surrounding descriptive/adverbial words. Multiple distinct known terms
     * are ambiguous and are deliberately rejected by the caller.
     */
    private fun resolveKnownTerm(segment: String, isSubject: Boolean): String? {
        val mappings = LinkedHashMap<String, String>()
        frequencies.keys.forEach { key ->
            val canonical = if (isSubject) key.first else key.third
            mappings[canonical] = canonical
        }
        val aliases = if (isSubject) subjectAliases else objectAliases
        mappings.putAll(aliases)
        val found = mappings.entries.filter { (surface, _) ->
            val pattern = Regex(
                "(?<![\\p{L}\\p{N}])" + Regex.escape(surface) + "(?![\\p{L}\\p{N}])",
            )
            pattern.containsMatchIn(segment)
        }.map { it.value }.distinct()
        return found.singleOrNull()
    }

    private fun containsKnownTerm(segment: String, isSubject: Boolean): Boolean {
        val mappings = LinkedHashMap<String, String>()
        frequencies.keys.forEach { key ->
            val canonical = if (isSubject) key.first else key.third
            mappings[canonical] = canonical
        }
        mappings.putAll(if (isSubject) subjectAliases else objectAliases)
        return mappings.keys.any { surface ->
            Regex(
                "(?<![\\p{L}\\p{N}])" + Regex.escape(surface) + "(?![\\p{L}\\p{N}])",
            ).containsMatchIn(segment)
        }
    }

    private fun normalizedKey(example: RelationExample): Triple<String, String, String> {
        val subject = normalize(example.subject)
        val relation = normalize(example.relation)
        val objectValue = normalize(example.objectValue)
        require(subject.isNotBlank() && relation.isNotBlank() && objectValue.isNotBlank())
        require(subject.length <= MAX_TERM_CHARS && relation.length <= MAX_TERM_CHARS &&
            objectValue.length <= MAX_TERM_CHARS)
        return Triple(subject, relation, objectValue)
    }

    private fun cleanTerm(value: String): String = normalize(value)
        .replace(LEADING_FILLER, "")
        // Keep a narrow negation marker out of the subject/object term; polarity
        // is captured separately by extractWithPolarityFromText.
        .replace(Regex("\\s+(?:не|not|never)$", RegexOption.IGNORE_CASE), "")
        .replace(TRAILING_PUNCTUATION, "")
        .trim()

    private fun writeProvenance(output: DataOutputStream, record: RelationProvenance) {
        output.writeUTF(record.subject); output.writeUTF(record.relation); output.writeUTF(record.objectValue)
        output.writeUTF(record.source); output.writeUTF(record.decision); output.writeUTF(record.reviewStatus)
        output.writeInt(record.evidenceSentences.size); record.evidenceSentences.forEach(output::writeUTF)
        output.writeInt(record.conflictingObjects.size); record.conflictingObjects.forEach(output::writeUTF)
    }

    private fun readProvenance(input: DataInputStream): RelationProvenance {
        val subject=input.readUTF(); val relation=input.readUTF(); val obj=input.readUTF()
        val source=input.readUTF(); val decision=input.readUTF(); val reviewStatus=input.readUTF()
        require(subject.isNotBlank() && relation.isNotBlank() && obj.isNotBlank())
        require(subject.length<=MAX_TERM_CHARS && relation.length<=MAX_TERM_CHARS && obj.length<=MAX_TERM_CHARS)
        require(source.length<=64 && decision.isNotBlank() && decision.length<=MAX_PROVENANCE_TEXT_CHARS)
        require(reviewStatus in setOf("UNREVIEWED", "UNDER_REVIEW", "DISPUTED", "CONFIRMED", "SUPERSEDED"))
        val evidenceCount=input.readInt(); require(evidenceCount in 0..MAX_DISCOVERY_EVIDENCE_SENTENCES)
        val evidence=List(evidenceCount) { input.readUTF().also { require(it.length<=MAX_PROVENANCE_TEXT_CHARS) } }
        val conflictCount=input.readInt(); require(conflictCount in 0..MAX_PROVENANCE_ITEMS)
        val conflicts=List(conflictCount) { input.readUTF().also { require(it.length<=MAX_TERM_CHARS) } }
        return RelationProvenance(subject,relation,obj,source,decision,evidence,conflicts,reviewStatus)
    }

    private fun isUsableTerm(value: String): Boolean =
        value.isNotBlank() && value.length <= MAX_TERM_CHARS &&
            value.split(Regex("\\s+")).size <= MAX_TERM_WORDS &&
            value !in FILLER_TERMS

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е').replace(Regex("\\s+"), " ").trim()

    private companion object {
        const val SNAPSHOT_MAGIC_V7 = 0x414E4358
        const val MAX_EXAMPLES = 16_384
        const val MAX_RELATIONS = 8_192
        const val MAX_RELATION_ALIASES = 4_096
        const val MAX_TERM_ALIASES = 4_096
        const val MAX_ALIASES_PER_CALL = 256
        const val MIN_ALIAS_CONFIRMATIONS = 2
        const val MAX_ALIAS_CONFIRMATIONS = 100
        const val MIN_DISCOVERY_EVIDENCE = 2
        const val MAX_DISCOVERY_EVIDENCE_SENTENCES = 16
        const val MAX_REJECTED_HISTORY = 512
        const val MAX_PROVENANCE_ITEMS = 32
        const val MAX_PROVENANCE_TEXT_CHARS = 2048
        const val MAX_RELATION_WORDS = 4
        const val MAX_TERM_CHARS = 256
        const val MAX_SNAPSHOT_CHARS = 2 * 1024 * 1024
        const val DEFAULT_LIMIT = 8
        const val MAX_LIMIT = 32
        const val MAX_TEXT_CHARS = 64_000
        const val MAX_SENTENCES = 512
        const val MAX_ANTECEDENT_SENTENCES = 3
        const val MAX_EXTRACTED_EXAMPLES = 1_024
        const val MAX_TERM_WORDS = 12
        val FEMININE_SOFT_SIGN_NOUNS = setOf("память", "связь", "скорость", "мощность", "область")
        val SENTENCE_BOUNDARY = Regex("[.!?;\\n]+")
        val CLAUSE_CONNECTOR = Regex("(?:,\\s*|\\s+)(?:и|а|но|однако)(?:\\s+)")
        val LEADING_FILLER = Regex("^(?:это|также|затем|однако|система|устройство)\\s+")
        val TRAILING_PUNCTUATION = Regex("[,.:!?]+$")
        val FILLER_TERMS = setOf("это", "также", "затем", "однако")
        val ANAPHORIC_SUBJECT_PRONOUNS = setOf("он", "она", "оно", "они", "этот", "эта", "это", "эти")
        val ANAPHORIC_OBJECT_PRONOUNS = setOf("его", "ее", "её", "их", "ему", "ей", "им", "ими", "него", "нее", "неё", "них", "нему", "ней", "ними")
    }
}
