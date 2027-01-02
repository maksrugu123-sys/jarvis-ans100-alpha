package org.jarvis.ans100.alpha.data

import java.util.Locale

/**
 * First ANS-owned response realizer.
 *
 * It has no external-model dependency. It uses the
 * ANS-owned recurrent decoder when its output is eligible, with Core analysis,
 * approved memories and dialogue safeguards for the remaining response paths.
 *
 * Without a trained sequence snapshot it falls back to bounded neuro-symbolic
 * composition. When a trained ANS decoder is available, eligible prompts may
 * use its learned token-by-token output. The trace records the selected path.
 */
class ANS100NeuralResponseGenerator(
    private val sequenceLanguageModule: ANS100TrainableLanguageModule? = null,
    private val transferredDecisionIndex: ANS100TransferredRepresentationIndex? = null,
    private val transferApplicabilityEvaluator: ANS100TransferApplicabilityEvaluator = ANS100TransferApplicabilityEvaluator(),
    /** Only predicates explicitly known to have one active value are audited as exclusive. */
    private val exclusiveMemoryPredicates: Set<String> = setOf("имеет статус"),
) : LocalResponseEngine {

    override fun lastUsedTransferRepresentationIds(): List<String> =
        lastTrace.usedTransferRepresentationIds.toList()

    /** Verified external outcomes may be recorded by a future trusted tool-ingestion path. */
    fun recordVerifiedTransferOutcome(
        representationId: String,
        reward: Double,
        source: ANS100AdaptiveLearningCycle.EvidenceSource,
        evidenceRef: String,
    ): Boolean = transferApplicabilityEvaluator.recordVerifiedOutcome(
        representationId, reward, source, evidenceRef,
    )

    data class GenerationTrace(
        val strategy: String,
        val source: String,
        val usedMemoryIds: List<String>,
        /** Exact transferred examples inserted into this response's context. */
        val usedTransferRepresentationIds: List<String> = emptyList(),
        val usedNeuralReadout: Boolean,
        val confidence: Double,
        val selectedDecisionCandidateId: String? = null,
        val selectedDecisionEvidenceIds: List<String> = emptyList(),
        val decisionContextPrepared: Boolean = false,
        val selectedDecisionMemoryIds: List<String> = emptyList(),
        val decisionMemoryContextPrepared: Boolean = false,
        val learnedQualityScore: Double? = null,
        val learnedQualityIssues: List<String> = emptyList(),
        val taskCompletionStatus: String? = null,
        val taskCompletionVerifiedSteps: Int = 0,
        val taskCompletionPlannedSteps: Int = 0,
        val taskAnswerAuditStatus: String? = null,
        val taskAnswerSupportCoverage: Double? = null,
    )

    data class LearnedGenerationQuality(
        val score: Double,
        val accepted: Boolean,
        val issues: List<String>,
        val promptAnchorCoverage: Double = 0.5,
    )

    @Volatile
    var lastTrace: GenerationTrace = GenerationTrace(
        strategy = "not_started",
        source = "none",
        usedMemoryIds = emptyList(),
        usedNeuralReadout = false,
        confidence = 0.0,
    )
        private set

    override val backendLabel: String = "ANS-100 Neural Response v1 · локально"
    override val supportsWorkspaceMemory: Boolean = true

    override fun respond(
        prompt: String,
        recentHistory: List<LocalConversationMessage>,
    ): String = generate(prompt, recentHistory, emptyList(), null, null, null)

    override fun respond(
        prompt: String,
        recentHistory: List<LocalConversationMessage>,
        memoryContext: List<LocalWorkspaceMemory>,
        signalContext: ConversationSignalContext?,
    ): String = generate(prompt, recentHistory, memoryContext, signalContext, null, null)

    override fun respond(
        prompt: String,
        recentHistory: List<LocalConversationMessage>,
        memoryContext: List<LocalWorkspaceMemory>,
        signalContext: ConversationSignalContext?,
        understandingContext: LocalUnderstanding?,
    ): String = generate(prompt, recentHistory, memoryContext, signalContext, understandingContext, null)

    override fun respond(
        prompt: String,
        recentHistory: List<LocalConversationMessage>,
        memoryContext: List<LocalWorkspaceMemory>,
        signalContext: ConversationSignalContext?,
        understandingContext: LocalUnderstanding?,
        dialogueNeuralAnalysis: DialogueNeuralAnalysis?,
    ): String = generate(
        prompt, recentHistory, memoryContext, signalContext, understandingContext, dialogueNeuralAnalysis,
    )

    private fun generate(
        prompt: String,
        history: List<LocalConversationMessage>,
        memories: List<LocalWorkspaceMemory>,
        signal: ConversationSignalContext?,
        understanding: LocalUnderstanding?,
        neural: DialogueNeuralAnalysis?,
    ): String {
        val clean = prompt.trim()
        require(clean.isNotEmpty() && clean.length <= LocalConversationRepository.MAX_MESSAGE_CHARS)
        val normalized = normalize(clean)
        val parsed = understanding ?: LocalUnderstandingPipeline().analyze(clean, history)
        // A completed hybrid decision is a hard response contract, not optional context.
        // Never let a learned sequence or symbolic fallback override clarification/abstention.
        val suppliedHybridDecision = neural?.hybridDecision
        val hybridDecision = suppliedHybridDecision?.takeIf {
            it.decisionProducer == ANS100DecisionProducer.HYBRID_POPULATION_CONTROLLER_V1 &&
                it.topologyVersion == ANS100TopologyVersion.HYBRID_SPARSE_POPULATIONS_V1
        }
        if (suppliedHybridDecision != null && hybridDecision == null) {
            val reason = "Решение ANS-100 не прошло проверку версии и происхождения; ответ не сформирован."
            lastTrace = GenerationTrace(
                strategy = "hybrid_decision_rejected",
                source = "invalid_hybrid_decision",
                usedMemoryIds = emptyList(),
                usedTransferRepresentationIds = emptyList(),
                usedNeuralReadout = true,
                confidence = 0.0,
            )
            return reason
        }
        when (hybridDecision?.status) {
            ANS100DecisionStatus.NEEDS_CLARIFICATION -> {
                val answer = hybridDecision?.abstentionReason
                    ?: "Нужно уточнить недостающий контекст."
                lastTrace = GenerationTrace(
                    strategy = "hybrid_needs_clarification",
                    source = "ans100_hybrid_decision",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = true,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(answer, parsed.taskMemoryContext)
            }
            ANS100DecisionStatus.ABSTAINED -> {
                val answer = hybridDecision.abstentionReason
                    ?: "ANS-100 не получил достаточной опоры для ответа."
                lastTrace = GenerationTrace(
                    strategy = "hybrid_abstained",
                    source = "ans100_hybrid_decision",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = true,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(answer, parsed.taskMemoryContext)
            }
            ANS100DecisionStatus.SELECTED -> {
                if (hybridDecision?.selectedCandidateId != ANS100CandidateSlotContract.Slot.ANSWER.candidateId) {
                    val reason = "ANS-100 выбрал не маршрут ответа; генерация текста остановлена."
                    lastTrace = GenerationTrace(
                        strategy = "hybrid_non_answer_candidate",
                        source = "ans100_hybrid_decision",
                        usedMemoryIds = emptyList(),
                        usedTransferRepresentationIds = emptyList(),
                        usedNeuralReadout = true,
                        confidence = 0.0,
                    )
                    return reason
                }
            }
            null -> Unit
        }
        val decisionContext = hybridDecision?.let { buildHybridDecisionContext(it, memories) }.orEmpty()
        val selectedDecisionMemoryIds = hybridDecision?.selectedMemoryIds.orEmpty()
            .filter { memoryId ->
                memories.any {
                    it.id == memoryId && it.userApproved &&
                        it.supersededById == null && it.content.isNotBlank()
                }
            }
            .distinct()
            .take(MAX_MEMORIES_PER_REPLY)
        val decisionMemoryContextPrepared = selectedDecisionMemoryIds.isNotEmpty()
        val selectedDecisionCandidateId = hybridDecision?.selectedCandidateId
        val selectedDecisionCandidate = hybridDecision?.candidates?.firstOrNull {
            it.candidateId == selectedDecisionCandidateId
        }
        val selectedDecisionEvidenceIds = selectedDecisionCandidate
            ?.supportingEvidenceIds.orEmpty()

        val queryTerms = terms(clean)
        // Retrieval produces candidates only. Applicability is assessed after intent
        // classification; lexical similarity alone never authorizes reuse.
        val transferredMatches = transferredDecisionIndex?.let { index ->
            runCatching {
                val query = ANS100SharedRepresentationEncoder.encode(
                    clean,
                    ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
                    ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
                    "query:live-dialogue",
                )
                index.findNearest(query.values, limit = 8, minimumSimilarity = MIN_TRANSFERRED_EXAMPLE_SIMILARITY)
            }.getOrDefault(emptyList())
        }.orEmpty()
        val rankedMemories = memories.asSequence()
            .filter { it.userApproved && it.supersededById == null && it.content.isNotBlank() }
            .map { memory ->
                val overlap = queryTerms.intersect(terms(memory.content + " " + memory.category)).size
                Triple(overlap, memory, queryTerms.isNotEmpty() && overlap.toDouble() / queryTerms.size >= MIN_MEMORY_MATCH_RATIO)
            }
            .filter { it.first > 0 && it.third }
            .sortedWith(compareByDescending<Triple<Int, LocalWorkspaceMemory, Boolean>> { it.first }
                .thenBy { it.second.id })
            .take(MAX_MEMORIES_PER_REPLY)
            .toList()
        val neuralSelectedMemories = hybridDecision?.selectedMemoryIds.orEmpty().mapNotNull { memoryId ->
            memories.firstOrNull {
                it.id == memoryId && it.userApproved &&
                    it.supersededById == null && it.content.isNotBlank()
            }
        }.distinctBy { it.id }.take(MAX_MEMORIES_PER_REPLY)
        // When ANS-100 supplied a decision, its memory selection is authoritative.
        // Lexical ranking remains a fallback only for legacy/non-hybrid calls;
        // it must not silently add memories the neural controller did not select.
        val selectedMemories = if (hybridDecision != null) {
            neuralSelectedMemories
        } else {
            rankedMemories.map { it.second }
        }

        // Audit only approved, active memories that actually survived retrieval.
        // Unknown predicates are not treated as single-valued; lexical overlap alone
        // never becomes a contradiction. A detected conflict blocks every later
        // response path, including the trained sequence decoder.
        if (sequenceLanguageModule != null && clean.length <= MAX_MEMORY_AUDIT_TEXT_CHARS) {
            val auditableMemories = selectedMemories
                .filter { it.content.length <= MAX_MEMORY_AUDIT_TEXT_CHARS }
                .take(MAX_AUDIT_MEMORIES)
                .map { it.id to it.content }
            if (auditableMemories.isNotEmpty()) {
                val audit = sequenceLanguageModule.auditApprovedMemoryAgainstRequest(
                    memoryTexts = auditableMemories,
                    requestText = clean,
                    exclusivePredicates = exclusiveMemoryPredicates,
                )
                if (audit.hasConflict) {
                    lastTrace = GenerationTrace(
                        strategy = "approved_memory_conflict_needs_clarification",
                        source = "semantic_claim_audit_before_generation",
                        usedMemoryIds = selectedMemories.map { it.id },
                        usedTransferRepresentationIds = emptyList(),
                        usedNeuralReadout = hybridDecision != null,
                        confidence = 0.0,
                    )
                    return "В одобренной памяти обнаружено противоречие с текущим сообщением. Я не буду выбирать одну из версий автоматически. Уточни, какое утверждение считать актуальным."
                }
            }
        }

        val neuralIntent = neural?.takeIf {
            it.classifierTrainedExamples >= MIN_TRAINED_EXAMPLES &&
                it.outputSpikeCount > 0 &&
                !it.classifierLabel.isNullOrBlank() &&
                (it.classifierConfidenceMargin ?: 0.0) >= MIN_NEURAL_MARGIN
        }?.classifierLabel
        val intent = when {
            isSelfDescriptionQuestion(normalized) -> "self_description"
            isMetaGuessingQuestion(normalized) -> "meta_reasoning_question"
            isCapabilityQuestion(normalized) -> "capability_question"
            parsed.dialogueState.pendingAssistantOffer.isNotBlank() &&
                parsed.contextReference.status == "selected" && isAffirmativeFollowThrough(clean) -> "continuation"
            parsed.intent == "statement_or_unknown" && neuralIntent != null -> neuralIntent
            else -> parsed.intent
        }
        val applicableTransferredMatches = if (intent == "question" || intent == "explanation") {
            transferredMatches.filter { match ->
                transferApplicabilityEvaluator.assess(
                    candidate = match.candidate,
                    cosineSimilarity = match.cosineSimilarity,
                    targetDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
                    taskIntent = intent,
                ).applicable
            }.take(2)
        } else {
            emptyList()
        }
        val transferredExamples = applicableTransferredMatches.map {
            it.candidate.content.take(MAX_TRANSFERRED_EXAMPLE_CHARS)
        }
        val usedTransferRepresentationIds = applicableTransferredMatches.map {
            it.candidate.representationId
        }
        val confidence = if (intent == neuralIntent) {
            ((neural?.classifierConfidenceMargin ?: 0.0) / 100.0).coerceIn(0.0, 1.0)
        } else {
            parsed.intentConfidence
        }

        val asksForHypothesis = Regex("(гипотез|предположен|проверь|проверить|опроверг)", RegexOption.IGNORE_CASE)
            .containsMatchIn(clean)
        if (asksForHypothesis && selectedMemories.isEmpty()) {
            val hypothesisAnswer = sequenceLanguageModule?.relationHypothesisAnswer(clean)
            if (hypothesisAnswer != null) {
                lastTrace = GenerationTrace(
                    strategy = "audited_relation_hypotheses",
                    source = "persistent_relation_hypothesis_audit_with_counterexamples",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(hypothesisAnswer, parsed.taskMemoryContext)
            }
        }

        if (selectedMemories.isEmpty()) {
            val taskReasoningAnswer = sequenceLanguageModule?.relationReasoningTaskAnswer(clean)
            if (taskReasoningAnswer != null) {
                lastTrace = GenerationTrace(
                    strategy = "decomposed_evidence_reasoning",
                    source = "bounded_request_decomposition_with_dependency_gated_relation_audits",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(taskReasoningAnswer, parsed.taskMemoryContext)
            }
        }

        // Explicit relation memory is a structured answer source, not a decorative
        // note. Prefer it over unconstrained sequence completion for factual questions.
        val asksForHypothesis = Regex("(гипотез|предположен|проверь|проверить|опроверг)", RegexOption.IGNORE_CASE)
            .containsMatchIn(clean)
        if ((intent in setOf("question", "explanation") || asksForHypothesis) && selectedMemories.isEmpty()) {
            val relationReasoningAnswer = sequenceLanguageModule?.relationReasoningAnswer(clean)
            if (relationReasoningAnswer != null) {
                lastTrace = GenerationTrace(
                    strategy = "evidence_driven_relation_reasoning",
                    source = "persistent_relation_evidence_compare_and_select",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(relationReasoningAnswer, parsed.taskMemoryContext)
            }
            val relationHypothesisAnswer = sequenceLanguageModule?.relationHypothesisAnswer(clean)
            if (relationHypothesisAnswer != null) {
                lastTrace = GenerationTrace(
                    strategy = "audited_relation_hypotheses",
                    source = "persistent_relation_hypothesis_audit_with_counterexamples",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(relationHypothesisAnswer, parsed.taskMemoryContext)
            }
            val relationPatternAnswer = sequenceLanguageModule?.relationPatternAnswer(clean)
            if (relationPatternAnswer != null) {
                lastTrace = GenerationTrace(
                    strategy = "audited_relation_patterns",
                    source = "persistent_relation_pattern_audit_with_conflict_checks",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(relationPatternAnswer, parsed.taskMemoryContext)
            }
            val relationPathAnswer = sequenceLanguageModule?.relationPathAnswer(clean)
            if (relationPathAnswer != null) {
                lastTrace = GenerationTrace(
                    strategy = "retrieved_relation_path",
                    source = "persistent_relation_path_with_edge_provenance",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(relationPathAnswer, parsed.taskMemoryContext)
            }
            val relationAnswer = sequenceLanguageModule?.relationAnswer(clean)
            if (relationAnswer != null) {
                lastTrace = GenerationTrace(
                    strategy = "retrieved_concept_relation",
                    source = "persistent_relation_memory_with_provenance",
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
                    confidence = 0.0,
                )
                return appendTaskAuditNotes(relationAnswer, parsed.taskMemoryContext)
            }
        }

        var learnedQuality: LearnedGenerationQuality? = null
        // Prefer learned token-by-token generation only after the decoder has
        // been explicitly trained and its output passes conservative bounds.
        // Critical capability/correction paths remain deterministic and inspectable.
        if (intent !in setOf(
            "capability_question", "self_description", "meta_reasoning_question",
            "correction", "greeting", "thanks", "farewell", "action_request",
        )) {
            val learnedAssociationContext = sequenceLanguageModule
                ?.associationContext(clean)
                .orEmpty()
            val modelContext = buildGenerationContext(
                history,
                decisionContext,
                learnedAssociationContext,
            )
            // With no history, decision, or learned association hints, feed the exact prompt alone.
            // Statistical associations are explicitly labelled as hints, never verified facts.
            val spikingNeuronIds = neural?.hybridSpikingNeuronIds.orEmpty()
            val spikeEvents = neural?.hybridSpikeEvents.orEmpty()
            val spikeReadoutActive = if (spikeEvents.isNotEmpty()) {
                sequenceLanguageModule?.hasSpikeTokenAssociations(spikeEvents) == true
            } else {
                sequenceLanguageModule?.hasSpikeTokenAssociations(spikingNeuronIds) == true
            }
            val approvedMemoryTexts = selectedMemories
                .filter { it.userApproved && it.supersededById == null && it.content.isNotBlank() }
                .take(MAX_AUDIT_MEMORIES)
                .map { it.content.take(MAX_MEMORY_AUDIT_TEXT_CHARS) }
            val learned = sequenceLanguageModule?.let { module ->
                if (modelContext.isBlank()) {
                    module.generate(clean, spikingNeuronIds, spikeEvents, approvedMemoryTexts)
                } else {
                    module.generateWithContext(
                        clean, modelContext, spikingNeuronIds, spikeEvents, approvedMemoryTexts,
                    )
                }
            }
            if (learned != null && learned.text.isBlank()) {
                lastTrace = GenerationTrace(
                    strategy = "generated_response_conflict_needs_clarification",
                    source = "approved_memory_beam_validation",
                    usedMemoryIds = selectedMemories.map { it.id },
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = true,
                    confidence = 0.0,
                )
                return "Варианты ответа противоречат одобренным сведениям. Уточни, какое из сохранённых утверждений верно."
            }
            learnedQuality = learned?.let { evaluateLearnedGeneration(it, clean) }
            if (learned != null && learnedQuality?.accepted == true) {
                lastTrace = GenerationTrace(
                    strategy = "learned_sequence_generation",
                    source = when {
                        spikeReadoutActive && hybridDecision != null ->
                            "trained_ans100_recurrent_decoder+spike_token_readout+hybrid_selected_answer"
                        spikeReadoutActive -> "trained_ans100_recurrent_decoder+supervised_spike_token_readout"
                        hybridDecision != null -> "trained_ans100_recurrent_decoder+hybrid_selected_answer"
                        else -> "trained_ans100_recurrent_decoder"
                    },
                    usedMemoryIds = emptyList(),
                    usedTransferRepresentationIds = emptyList(),
                    usedNeuralReadout = true,
                    confidence = learned.meanTokenConfidence,
                    learnedQualityScore = learnedQuality?.score,
                    learnedQualityIssues = learnedQuality?.issues.orEmpty(),
                    selectedDecisionCandidateId = hybridDecision?.selectedCandidateId,
                    selectedDecisionEvidenceIds = selectedDecisionEvidenceIds,
                    decisionContextPrepared = decisionContext.isNotBlank(),
                    selectedDecisionMemoryIds = selectedDecisionMemoryIds,
                    decisionMemoryContextPrepared = decisionMemoryContextPrepared,
                )
                return appendTaskAuditNotes(learned.text.replaceFirstChar { it.uppercase(Locale.ROOT) }, parsed.taskMemoryContext)
            }
        }
        val source = when {
            hybridDecision != null -> "hybrid_selected_answer_plus_core"
            intent == neuralIntent -> "trained_neural_readout_plus_core"
            selectedMemories.isNotEmpty() -> "approved_memory_plus_core"
            transferredExamples.isNotEmpty() -> "cross_task_correction_examples_plus_core"
            else -> "core_analysis_and_dialogue"
        }

        val answer = when (intent) {
            "greeting" -> "Привет! Я JARVIS. Я формирую этот ответ собственным локальным ANS-механизмом, без предобученных весов. Что будем разбирать?"
            "thanks" -> "Пожалуйста! Я сохранил ход диалога и готов продолжить."
            "farewell" -> "До связи! История нашей беседы остаётся на устройстве."
            "capability_question" -> capabilityReply()
            "meta_reasoning_question" -> metaReasoningReply()
            "self_description" -> selfDescriptionReply()
            "correction" -> "Понял, ты указываешь на ошибку в предыдущем ответе. Какая именно часть неверна? Я сопоставлю её с исходным сообщением и сохранёнными сведениями."
            "comparison" -> comparisonReply(parsed, selectedMemories)
            "explanation" -> generativeKnowledgeReply(clean, parsed, selectedMemories, transferredExamples)
            "question" -> generativeKnowledgeReply(clean, parsed, selectedMemories, transferredExamples)
            "action_request" -> actionReply(parsed)
            "continuation" -> continuationReply(clean, parsed, history)
            else -> statementReply(clean, parsed, selectedMemories, normalized)
        }

        lastTrace = GenerationTrace(
            strategy = intent,
            source = source,
            usedMemoryIds = selectedMemories.map { it.id },
            usedTransferRepresentationIds = usedTransferRepresentationIds,
            usedNeuralReadout = hybridDecision != null || intent == neuralIntent,
            confidence = confidence,
            selectedDecisionCandidateId = hybridDecision?.selectedCandidateId,
            selectedDecisionEvidenceIds = selectedDecisionEvidenceIds,
            decisionContextPrepared = decisionContext.isNotBlank(),
            selectedDecisionMemoryIds = selectedDecisionMemoryIds,
            decisionMemoryContextPrepared = decisionMemoryContextPrepared,
            learnedQualityScore = learnedQuality?.score,
            learnedQualityIssues = learnedQuality?.issues.orEmpty(),
        )
        return appendTaskAuditNotes(answer, parsed.taskMemoryContext)
    }

    /**
     * Packs recent dialogue turns and the selected, bounded ANS-100 answer route
     * into the recurrent prompt. Heuristic plans and untrained memory markers
     * remain excluded; decision evidence references are routing signals, not facts.
     */
    internal fun buildGenerationContext(
        history: List<LocalConversationMessage>,
        decisionContext: String = "",
        learnedAssociationContext: String = "",
    ): String = buildString {
        val recent = history.takeLast(MAX_CONTEXT_HISTORY_MESSAGES)
        if (recent.isNotEmpty()) {
            append("[dialogue context] ")
            recent.forEach { message ->
                append(if (message.role == ConversationRole.USER) "user: " else "ans: ")
                append(message.text.take(MAX_CONTEXT_MESSAGE_CHARS))
                append(" ")
            }
        }
        if (decisionContext.isNotBlank()) {
            append(" ")
            append(decisionContext.take(MAX_NEURAL_CONTEXT_CHARS))
        }
        if (learnedAssociationContext.isNotBlank()) {
            append(" [learned associations — statistical hints, not verified facts] ")
            append(learnedAssociationContext.take(MAX_NEURAL_CONTEXT_CHARS))
        }
    }

    /**
     * Carries the actual hybrid choice into the learned decoder context.
     * Only the selected candidate is exposed as the active route; its evidence
     * references and response constraints remain labelled as signals, not facts.
     */
    internal fun buildHybridDecisionContext(
        decision: ANS100Decision,
        memories: List<LocalWorkspaceMemory> = emptyList(),
    ): String {
        if (decision.status != ANS100DecisionStatus.SELECTED ||
            decision.selectedCandidateId != ANS100CandidateSlotContract.Slot.ANSWER.candidateId
        ) return ""
        val selected = decision.candidates.firstOrNull {
            it.candidateId == decision.selectedCandidateId
        } ?: return ""
        val selectedMemories = decision.selectedMemoryIds.asSequence()
            .mapNotNull { memoryId ->
                memories.firstOrNull {
                    it.id == memoryId && it.userApproved &&
                        it.supersededById == null && it.content.isNotBlank()
                }
            }
            .distinctBy { it.id }
            .take(MAX_MEMORIES_PER_REPLY)
            .toList()
        return buildString {
            append("[ANS-100 selected response route] ")
            append("goal: ")
            append(decision.responseGoal.take(if (selectedMemories.isNotEmpty()) 80 else 180))
            append("; candidate: ")
            append(selected.candidateId)
            append(" — ")
            append(selected.summary.take(if (selectedMemories.isNotEmpty()) 80 else 180))
            selectedMemories.forEachIndexed { index, memory ->
                append("; selected approved memory ")
                append(index + 1)
                append(" (")
                append(memory.category.take(24))
                append("): ")
                append(memory.content.take(100))
                append(". Memory is user-approved context, not independently verified truth")
            }
            if (selected.supportingEvidenceIds.isNotEmpty()) {
                append("; support signals: ")
                append(selected.supportingEvidenceIds.take(8).joinToString(","))
            }
            if (selected.conflictingEvidenceIds.isNotEmpty()) {
                append("; conflict signals: ")
                append(selected.conflictingEvidenceIds.take(8).joinToString(","))
            }
            if (decision.uncertainty.isNotEmpty()) {
                append("; uncertainty: ")
                append(decision.uncertainty.joinToString(","))
            }
            if (decision.responseConstraints.isNotEmpty()) {
                append("; constraints: ")
                append(decision.responseConstraints.take(4).joinToString("; ") { it.take(100) })
            }
            append(". Treat these as routing signals, not verified facts.")
        }.take(MAX_NEURAL_CONTEXT_CHARS)
    }

    private fun evidenceReply(
        understanding: LocalUnderstanding,
        memories: List<LocalWorkspaceMemory>,
    ): String {
        if (memories.isNotEmpty()) {
            val facts = memories.joinToString("\n") { memory ->
                "• ${memory.content.take(MAX_MEMORY_TEXT_CHARS)}"
            }
            return "Я нашёл совпадения в подтверждённой памяти JARVIS:\n$facts\n\nЭто сведения из сохранённой памяти, а не независимая проверка фактов."
        }
        val focus = (understanding.keyTerms + understanding.entities).distinct().take(4)
        return if (focus.isEmpty()) {
            "Я попробую ответить самостоятельно: сначала разберу смысл вопроса, затем предложу наиболее вероятное объяснение. Если данных окажется мало, обозначу предположения отдельно от фактов."
        } else {
            "Предварительный ответ по теме «${focus.joinToString(", ")}»: я могу построить рабочее объяснение из смысла вопроса и общих связей, даже если в моей памяти нет готового ответа. Сначала рассмотрю возможные причины и варианты, затем отмечу, что требует проверки. Это будет обоснованная гипотеза, а не подтверждённый факт."
        }
    }

    private fun actionReply(understanding: LocalUnderstanding): String {
        if (understanding.reasoningPlan.requiresClarification) {
            return understanding.reasoningPlan.clarificationQuestion.ifBlank {
                "Чтобы продолжить, мне нужно одно уточнение: какой результат ты ожидаешь?"
            }
        }
        val symbolic = understanding.reasoningResult
        if (symbolic == null || symbolic.status != LocalReasoningStatus.SOLVED) {
            val status = symbolic?.status?.name?.lowercase(Locale.ROOT)
            return when (status) {
                "search_limit", "depth_limit" ->
                    "Я начал проверку зависимостей, но достиг ограничения поиска и не буду выдавать неполный маршрут за готовый план. Уточни желаемый результат или раздели задачу на более короткие этапы."
                else ->
                    "Я распознал просьбу о действии, но проверка зависимостей не нашла полного плана. Уточни желаемый результат или необходимые исходные условия."
            }
        }
        val steps = symbolic.steps.take(MAX_PLAN_STEPS)
        if (steps.isEmpty()) {
            return "Проверка структуры завершилась без конкретных шагов. Внешние действия не выполнялись."
        }
        return "Я проверил ограниченную последовательность зависимостей и построил предварительный план:\n" +
            steps.mapIndexed { index, step -> "${index + 1}. $step" }.joinToString("\n") +
            "\n\nЭто только структурная проверка плана: факты не подтверждены, внешние действия не выполнялись."
    }

    private fun comparisonReply(
        understanding: LocalUnderstanding,
        memories: List<LocalWorkspaceMemory>,
    ): String {
        val options = (understanding.entities + understanding.keyTerms)
            .distinct().take(4)
        if (memories.isNotEmpty()) {
            return "Для сравнения я нашёл такие сохранённые сведения:\n" +
                memories.joinToString("\n") { "• ${it.content.take(MAX_MEMORY_TEXT_CHARS)}" } +
                "\n\nЧтобы сравнение было точным, нужны одинаковые критерии для обоих вариантов."
        }
        return if (options.size >= 2) {
            val pair = options.take(2)
            "Я выделил варианты: ${pair[0]} и ${pair[1]}. Пока у меня нет подтверждённых характеристик этих вариантов, поэтому не буду выдумывать победителя. " +
                "Могу начать сравнение по общей схеме: назначение и принцип работы, сильные стороны, ограничения, ресурсы и подходящие сценарии. " +
                "Предварительный вывод можно будет сделать после проверки одинаковых критериев для обоих вариантов."
        } else {
            "Я распознал запрос на сравнение, но не смог надёжно выделить оба варианта. Напиши их названия — тогда я предложу общие критерии и предварительный разбор, отдельно отметив неподтверждённые сведения."
        }
    }

    private fun continuationReply(
        prompt: String,
        understanding: LocalUnderstanding,
        history: List<LocalConversationMessage>,
    ): String {
        val reference = understanding.contextReference
        if (reference.status != "selected") {
            return understanding.reasoningPlan.clarificationQuestion.ifBlank {
                "Я вижу несколько возможных тем. Какую именно продолжить?"
            }
        }
        val excerpt = reference.sourceAssistantMessage.ifBlank { reference.sourceUserMessage }
            .take(MAX_HISTORY_EXCERPT_CHARS)
        if (excerpt.isBlank() || history.isEmpty()) {
            return "Я понял, что нужно продолжить предыдущую тему, но связанный фрагмент не найден. Напомни, на чём мы остановились."
        }
        val acceptedOffer = understanding.dialogueState.pendingAssistantOffer.takeIf {
            it.isNotBlank() && isAffirmativeFollowThrough(prompt)
        }
        if ((reference.method == "adjacent_assistant_offer" || acceptedOffer != null) && isAffirmativeFollowThrough(prompt)) {
            val acceptedStep = extractAcceptedStep(acceptedOffer ?: reference.sourceAssistantMessage)
            return if (acceptedStep.isBlank()) {
                "Хорошо, продолжаю предыдущую тему. Я учту уже сказанное и не буду просить тебя повторять контекст."
            } else {
                "Хорошо, продолжаю с предложенного шага: «$acceptedStep». Я учитываю предыдущий разговор и перехожу к сути, а не начинаю обсуждение заново."
            }
        }
        val followUp = normalize(prompt).replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
        val previousAnswer = reference.sourceAssistantMessage.ifBlank { reference.sourceUserMessage }
            .take(MAX_HISTORY_EXCERPT_CHARS)
        return when {
            followUp in setOf("почему", "а почему", "зачем", "а зачем", "why") ->
                "Ты спрашиваешь, почему я дал предыдущий ответ: «$previousAnswer». Я вернусь к его причине и проверю, какие сведения действительно её подтверждают, вместо того чтобы придумывать объяснение."
            followUp in setOf("как", "а как", "how") ->
                "Ты хочешь понять, как работает то, о чём мы говорили: «$previousAnswer». Продолжу объяснение именно с этого места."
            followUp in setOf("что это", "а что это", "что", "what") ->
                "Ты уточняешь, что именно означает мой предыдущий ответ: «$previousAnswer». Разберу это понятие, не теряя исходную тему."
            followUp.contains("подробнее") ->
                "Конечно. Разверну предыдущую мысль: «$previousAnswer». Сохраню тему разговора и объясню её по шагам."
            followUp.contains("дальше") || followUp == "продолжай" ->
                "Продолжаю с того места, где мы остановились. Последняя мысль была такой: «$previousAnswer»."
            else ->
                "Я связал твой вопрос с предыдущим ответом: «$previousAnswer». Продолжу эту тему. Если я выбрал не тот фрагмент, поправь меня."
        }
    }

    private fun isAffirmativeFollowThrough(prompt: String): Boolean {
        val tokens = TOKEN.findAll(normalize(prompt)).map { it.value }.toList()
        return tokens.isNotEmpty() && tokens.first() in AFFIRMATIVE_FOLLOW_THROUGH &&
            tokens.all { it in AFFIRMATIVE_FOLLOW_THROUGH || it in setOf("же", "это", "вот", "пожалуйста") }
    }

    private fun extractAcceptedStep(previousAssistantMessage: String): String {
        val clean = previousAssistantMessage.replace(Regex("\\s+"), " ").trim()
        if (clean.isBlank()) return ""
        val offer = Regex(
            """(?i)(?:следующий этап|следующий шаг|предлагаю|могу помочь|могу сделать|если хочешь)[^.!?]{0,260}[.!?]?""",
        ).find(clean)?.value
        val candidate = offer ?: clean
        return candidate.take(MAX_HISTORY_EXCERPT_CHARS)
    }

    private fun statementReply(
        prompt: String,
        understanding: LocalUnderstanding,
        memories: List<LocalWorkspaceMemory>,
        normalized: String,
    ): String {
        if (memories.isNotEmpty()) {
            return "Я сопоставил твоё сообщение с сохранённой памятью:\n" +
                memories.joinToString("\n") { "• ${it.content.take(MAX_MEMORY_TEXT_CHARS)}" } +
                "\n\nТы хочешь дополнить эти сведения или разобрать их?"
        }
        val focus = (understanding.keyTerms + understanding.entities).distinct().take(5)
        return when {
            normalized.startsWith("/status") ->
                "JARVIS отвечает собственным локальным ANS-генератором. Предобученные внешние веса в этом контуре не используются."
            normalized.startsWith("/help") ->
                "Я могу анализировать сообщения, учитывать историю и подтверждённую память, строить ограниченные планы и задавать уточняющие вопросы. Свободная обучаемая генерация текста пока находится в разработке."
            focus.isNotEmpty() ->
                "Я понял, что речь идёт о теме «${focus.joinToString(", ")}». Моя предварительная мысль: её стоит рассмотреть через цель, исходные условия и возможные последствия. Я могу предложить рабочую версию и затем уточнять её по ходу разговора — отсутствие готовой записи в памяти не мешает мне продолжать рассуждение."
            else ->
                "Я пока не выделил точный смысл сообщения, но не буду обрывать разговор. Попробую разобрать его по контексту и предложить предварительную интерпретацию. Если пойму неверно, ты сможешь меня поправить."
        }
    }

    private fun capabilityReply(): String =
        "Я могу вести диалог, разбирать смысл сообщений, удерживать несколько тем и возвращаться к ним, учитывать историю и подтверждённую память, формировать планы, помогать с кодом и проектами, а при подключённых инструментах — выполнять поиск и другие разрешённые действия. Я работаю собственным обучаемым ANS-механизмом без предобученных весов. Моя свободная генерация пока развивается, поэтому сложные ответы могут быть неточными, но я должен пытаться ответить, а не останавливаться на фразе «я не знаю»."

    private fun selfDescriptionReply(): String =
        "Я JARVIS — локальный экспериментальный ассистент на базе ANS-100. Моя задача — понимать сообщения, поддерживать связный диалог, помнить важные темы и помогать решать задачи. Я анализирую контекст, строю ответ собственным механизмом и постепенно развиваю обучаемую генерацию. Я не являюсь человеком и не использую готовые предобученные веса для этого ответа."

    private fun metaReasoningReply(): String =
        "Нет. Я не должен только догадываться. Если у меня есть надёжные сведения, я отвечаю по ним. Если знаний недостаточно, я всё равно формирую наиболее разумный предварительный ответ, объясняю ход рассуждения и отдельно помечаю предположения. Точную проверку фактов нельзя заменять догадкой, но нехватка памяти не должна заставлять меня прекращать разговор."

    private fun generativeKnowledgeReply(
        prompt: String,
        understanding: LocalUnderstanding,
        memories: List<LocalWorkspaceMemory>,
        transferredExamples: List<String> = emptyList(),
    ): String {
        if (memories.isNotEmpty()) return evidenceReply(understanding, memories)
        val normalized = normalize(prompt)
        val focus = (understanding.entities + understanding.keyTerms).distinct().take(4)
        val subject = focus.joinToString(", ").ifBlank { "этот вопрос" }
        val reasoning = when {
            normalized.contains("почему") || normalized.contains("зачем") ->
                "Вероятнее всего, ответ связан не с одной причиной, а с сочетанием условий. Я бы проверил исходные условия, сам механизм и то, что изменилось перед появлением результата. Затем можно исключить версии, которые не объясняют все наблюдения."
            normalized.contains("как") ->
                "Я разложу это на последовательность: что поступает на вход, какие действия или процессы происходят внутри, что влияет на результат и как его можно проверить. Такой разбор помогает получить рабочую модель даже без готовой записи в памяти."
            normalized.contains("кто") ->
                "Чтобы ответить, нужно установить, о ком или о чём идёт речь, отделить подтверждённые сведения от похожих имён и затем собрать краткое описание. Я не стану придумывать биографические детали, которых не могу обосновать."
            normalized.contains("где") || normalized.contains("когда") || normalized.contains("сколько") ->
                "Это вопрос с конкретным проверяемым ответом. Я могу сформировать предварительную оценку, но точное место, дату или число нельзя надёжно вывести только из формулировки — для этого нужен источник или дополнительные исходные данные."
            else ->
                "Мой предварительный разбор такой: сначала нужно определить основные свойства темы, затем понять, какие факторы на неё влияют, и проверить, какое объяснение лучше всего связывает их между собой. Я могу развить эту гипотезу дальше, не выдавая её за установленный факт."
        }
        val transferNote = transferredExamples.take(2).takeIf { it.isNotEmpty() }?.joinToString(
            separator = "\\n",
            prefix = "\\nПохожие примеры из ранее исправленных диалогов (это опыт, а не подтверждённый факт):\\n",
        ) { "• ${it.take(MAX_TRANSFERRED_EXAMPLE_CHARS)}" }.orEmpty()
        val associationNote = sequenceLanguageModule?.associationContext(prompt)?.takeIf { it.isNotBlank() }
            ?.let { "\\nНайденные статистические связи из обучения (не подтверждённые факты):\\n" + it }
            .orEmpty()
        val relationNote = sequenceLanguageModule?.relationContext(prompt)?.takeIf { it.isNotBlank() }
            ?.let { "\\nЯвно обученные отношения из примеров (требуют проверки источника):\\n" + it }
            .orEmpty()
        val leadIn = when {
            normalized.contains("почему") || normalized.contains("зачем") ->
                "Разберём возможные причины по теме «$subject». "
            normalized.contains("как") ->
                "Пошаговый разбор темы «$subject». "
            normalized.contains("кто") ->
                "Разбор вопроса о «$subject». "
            else ->
                "По теме «$subject»: "
        }
        return leadIn + reasoning + transferNote + associationNote + relationNote
    }

    private fun isCapabilityQuestion(normalized: String): Boolean = listOf(
        "что ты умеешь", "что умеешь", "твои возможности", "что можешь делать",
        "что ты можешь", "какие у тебя функции", "назови свои функции",
        "расскажи о своих возможностях",
    ).any(normalized::contains)

    private fun isSelfDescriptionQuestion(normalized: String): Boolean = listOf(
        "расскажи о себе", "рассказать о себе", "кто ты",
        "что ты за ассистент", "представься",
    ).any(normalized::contains)

    private fun isMetaGuessingQuestion(normalized: String): Boolean {
        val asksAboutAbility = normalized.contains("можешь") ||
            normalized.contains("умеешь") || normalized.contains("будешь")
        val mentionsGuessing = normalized.contains("догады") ||
            normalized.contains("угадыва") || normalized.contains("гадать") ||
            normalized.contains("предполаг")
        return asksAboutAbility && mentionsGuessing
    }

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace('ё', 'е')
        .trim()

    private fun terms(value: String): Set<String> =
        TOKEN.findAll(normalize(value)).map { it.value }.filterNot { it in STOP_WORDS }.toSet()

    private fun appendTaskAuditNotes(
        answer: String,
        context: LocalTaskMemoryContext?,
    ): String {
        val completion = context?.completionAudit
        val contentAudit = LocalTaskAnswerAudit.evaluate(answer, context)
        lastTrace = lastTrace.copy(
            taskCompletionStatus = completion?.status?.name,
            taskCompletionVerifiedSteps = completion?.verifiedStepCount ?: 0,
            taskCompletionPlannedSteps = completion?.plannedStepCount ?: 0,
            taskAnswerAuditStatus = contentAudit.status.name,
            taskAnswerSupportCoverage = contentAudit.coverage,
        )
        val notes = buildString {
            if (completion != null) append(taskCompletionAuditNote(completion))
            append(taskAnswerAuditNote(contentAudit))
        }
        return (answer + notes).take(LocalConversationRepository.MAX_MESSAGE_CHARS)
    }

    companion object {
        /**
         * Reports the machine-audited execution status in the final answer.
         * This checks plan steps and dependency handoffs, not semantic truth of prose.
         */
        internal fun taskAnswerAuditNote(audit: LocalTaskAnswerAudit): String =
            when (audit.status) {
                LocalTaskAnswerAuditStatus.SUPPORTED_BY_RESULTS ->
                    "\n\nСверка содержания: ключевые термины ответа найдены в проверенных результатах подзадач (лексическое совпадение; не доказательство смысловой эквивалентности)."
                LocalTaskAnswerAuditStatus.PARTIALLY_SUPPORTED ->
                    "\n\nСверка содержания: ответ отражает результаты не всех этапов. Недостаточно отражены этапы: " +
                        audit.unsupportedStepIds.joinToString(", ") + ". Проверь, не пропущены ли важные выводы."
                LocalTaskAnswerAuditStatus.UNSUPPORTED_BY_RESULTS ->
                    "\n\nСверка содержания: не найдено лексических подтверждений ответа в результатах выполненных этапов. Ответ нельзя считать подтверждённым этими результатами."
                LocalTaskAnswerAuditStatus.NO_VERIFIED_RESULTS ->
                    "\n\nСверка содержания невозможна: нет подтверждённых результатов подзадач."
                LocalTaskAnswerAuditStatus.INSUFFICIENT_TEXT ->
                    "\n\nСверка содержания невозможна: в результатах слишком мало проверяемого текста."
                LocalTaskAnswerAuditStatus.NO_PLAN -> ""
            }

        internal fun taskCompletionAuditNote(audit: LocalTaskCompletionAudit): String =
            when (audit.status) {
                LocalTaskCompletionStatus.VERIFIED_COMPLETE ->
                    "\n\nПроверка выполнения плана: подтверждены все этапы (" + audit.verifiedStepCount + "/" + audit.plannedStepCount + ") и их зарегистрированные зависимости. Это не доказывает истинность каждого утверждения ответа."
                LocalTaskCompletionStatus.INCOMPLETE ->
                    "\n\nПроверка выполнения задачи: подтверждено " + audit.verifiedStepCount + " из " + audit.plannedStepCount + " этапов. Полное решение не подтверждено; отсутствуют или не прошли проверку шаги: " + (audit.missingStepIds + audit.failedStepIds + audit.missingDependencyHandoffs).distinct().take(8).joinToString(", ") + "."
                LocalTaskCompletionStatus.INVALID_PLAN ->
                    "\n\nПроверка выполнения задачи: план признан некорректным. Выполнение не считается подтверждённым."
                LocalTaskCompletionStatus.NO_PLAN -> ""
            }
        /**
         * Rejects outputs that are technically decodable but too weak to present
         * as a learned answer. Confidence is only a model score, not factual
         * certainty; the repetition and size checks catch degenerate sequences.
         */
        internal fun evaluateLearnedGeneration(
            generation: ANS100TrainableSequenceDecoder.Generation,
            prompt: String = "",
        ): LearnedGenerationQuality {
            val text = generation.text.trim()
            val words = Regex("[\\p{L}\\p{N}]+")
                .findAll(text.lowercase(Locale.ROOT).replace('ё', 'е'))
                .map { it.value }
                .toList()
            val distinctWords = words.distinct().size
            val diversity = if (words.isEmpty()) 0.0 else distinctWords.toDouble() / words.size
            val promptWords = Regex("[\\p{L}\\p{N}]+")
                .findAll(prompt.lowercase(Locale.ROOT).replace('ё', 'е'))
                .map { it.value }
                .filter { it.length >= 3 && it !in STOP_WORDS }
                .distinct()
                .toList()
            val promptAnchorCoverage = if (promptWords.isEmpty()) 0.5 else {
                promptWords.count { it in words.toSet() }.toDouble() / promptWords.size
            }
            val maxWordFrequency = words.groupingBy { it }.eachCount().values.maxOrNull() ?: 0
            val repetitionRatio = if (words.isEmpty()) 1.0 else maxWordFrequency.toDouble() / words.size
            val hasSentenceEnding = text.lastOrNull() in setOf('.', '!', '?', '…')
            val confidence = generation.meanTokenConfidence.coerceIn(0.0, 1.0)
            val wordCoverageScore = (words.size / 4.0).coerceIn(0.0, 1.0) * 0.18
            val diversityScore = diversity * 0.18
            val confidenceScore = ((confidence - MIN_LEARNED_GENERATION_CONFIDENCE) / 0.45)
                .coerceIn(0.0, 1.0) * 0.22
            val completionScore = if (generation.stoppedAtEndToken || hasSentenceEnding) 0.14 else 0.05
            val lengthScore = (text.length / 40.0).coerceIn(0.0, 1.0) * 0.10
            val repetitionScore = (1.0 - ((repetitionRatio - 0.25) / 0.75).coerceAtLeast(0.0))
                .coerceIn(0.0, 1.0) * 0.10
            // Weak lexical anchor only: synonyms and paraphrases are not understood here.
            val promptAnchorScore = promptAnchorCoverage.coerceIn(0.0, 1.0) * 0.07
            val score = (wordCoverageScore + diversityScore + confidenceScore +
                completionScore + lengthScore + repetitionScore + promptAnchorScore).coerceIn(0.0, 1.0)
            val issues = buildList {
                if (generation.unknownPromptTokenCount > 0) add("unknown_prompt_tokens")
                if (generation.tokens.size < MIN_LEARNED_GENERATION_TOKENS) add("too_few_tokens")
                if (words.size < MIN_LEARNED_GENERATION_WORDS) add("too_few_words")
                if (diversity < MIN_LEARNED_WORD_DIVERSITY) add("low_word_diversity")
                if (repetitionRatio > MAX_LEARNED_WORD_REPETITION_RATIO) add("repetitive_text")
                if (confidence < MIN_LEARNED_GENERATION_CONFIDENCE) add("low_model_confidence")
                if (text.length < MIN_LEARNED_TEXT_CHARS) add("too_short")
                if (generation.text.length > LocalConversationRepository.MAX_MESSAGE_CHARS) add("too_long")
                if (score < MIN_LEARNED_QUALITY_SCORE) add("low_overall_quality")
            }
            return LearnedGenerationQuality(
                score = score,
                accepted = issues.isEmpty(),
                issues = issues,
                promptAnchorCoverage = promptAnchorCoverage,
            )
        }

        internal fun isEligibleLearnedGeneration(
            generation: ANS100TrainableSequenceDecoder.Generation,
        ): Boolean = evaluateLearnedGeneration(generation).accepted

        const val MAX_AUDIT_MEMORIES = 4
        const val MAX_MEMORY_AUDIT_TEXT_CHARS = 2_048
        const val MAX_CONTEXT_HISTORY_MESSAGES = 4
        const val MAX_CONTEXT_MESSAGE_CHARS = 280
        const val MAX_SYMBOLIC_REASONING_CONTEXT_CHARS = 1_200
        const val MAX_NEURAL_CONTEXT_CHARS = 500
        const val MAX_GENERATION_CONTEXT_CHARS = 3_500
        const val MAX_MEMORIES_PER_REPLY = 3
        const val MAX_TRANSFERRED_EXAMPLE_CHARS = 360
        const val MIN_TRANSFERRED_EXAMPLE_SIMILARITY = 0.28
        const val MAX_MEMORY_TEXT_CHARS = 420
        const val MAX_HISTORY_EXCERPT_CHARS = 360
        const val MAX_PLAN_STEPS = 4
        const val MIN_LEARNED_GENERATION_TOKENS = 2
        const val MIN_LEARNED_GENERATION_WORDS = 2
        const val MIN_LEARNED_GENERATION_CONFIDENCE = 0.08
        const val MIN_LEARNED_TEXT_CHARS = 3
        const val MIN_LEARNED_WORD_DIVERSITY = 0.50
        const val MAX_LEARNED_WORD_REPETITION_RATIO = 0.75
        const val MIN_LEARNED_QUALITY_SCORE = 0.58
        const val MAX_LEARNED_TOKEN_REPETITION = 3
        const val MIN_TRAINED_EXAMPLES = 3
        const val MIN_NEURAL_MARGIN = 0.15
        const val MIN_MEMORY_MATCH_RATIO = 0.20
        private val AFFIRMATIVE_FOLLOW_THROUGH = setOf(
            "давай", "да", "ок", "окей", "ладно", "поехали", "согласен", "yes", "yeah", "ok", "okay", "sure", "go",
        )
        private val TOKEN = Regex("[a-zа-яё0-9]{3,}")
        private val STOP_WORDS = setOf(
            "это", "как", "что", "для", "или", "мне", "можно", "когда", "где",
            "почему", "который", "которая", "которые", "есть", "чтобы", "надо",
        )
    }
}
