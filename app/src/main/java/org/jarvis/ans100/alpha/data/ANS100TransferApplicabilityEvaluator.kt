package org.jarvis.ans100.alpha.data

data class ANS100TransferOutcomeRecord(
    val representationId: String,
    val reward: Double,
    val evidenceRef: String,
)

/**
 * Conservative target-side gate for previously corrected cross-task examples.
 *
 * Lexical cosine is only a relevance feature. It is not truth, confidence in
 * the answer, or proof that applying an example will improve a task.
 */
class ANS100TransferApplicabilityEvaluator(
    initialOutcomes: Collection<ANS100TransferOutcomeRecord> = emptyList(),
    private val onChanged: (List<ANS100TransferOutcomeRecord>) -> Unit = {},
) {
    data class Assessment(
        val applicable: Boolean,
        val score: Double,
        val outcomeReliability: Double?,
        val reason: String,
    )

    private data class Outcome(val reward: Double, val evidenceRef: String)
    private val outcomes = LinkedHashMap<String, MutableList<Outcome>>()

    init {
        initialOutcomes.toList().takeLast(MAX_TRACKED_REPRESENTATIONS * MAX_OUTCOMES_PER_REPRESENTATION)
            .forEach { record ->
                if (isValidRecord(record)) {
                    val history = outcomes.getOrPut(record.representationId) { mutableListOf() }
                    if (history.none { it.evidenceRef == record.evidenceRef }) {
                        history += Outcome(record.reward, record.evidenceRef)
                        while (history.size > MAX_OUTCOMES_PER_REPRESENTATION) history.removeAt(0)
                    }
                }
                while (outcomes.size > MAX_TRACKED_REPRESENTATIONS) outcomes.remove(outcomes.keys.first())
            }
    }

    @Synchronized
    fun assess(
        candidate: ANS100CrossTaskRepresentationBridge.TransferCandidate,
        cosineSimilarity: Double,
        targetDomain: ANS100AdaptiveLearningCycle.TaskDomain,
        taskIntent: String,
    ): Assessment {
        if (candidate.targetDomain != targetDomain) return Assessment(false, 0.0, null, "wrong_target_domain")
        if (candidate.source != ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION &&
            candidate.source != ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME
        ) return Assessment(false, 0.0, null, "untrusted_provenance")
        if (taskIntent !in SUPPORTED_INTENTS) return Assessment(false, 0.0, null, "unsupported_task_intent")
        if (!cosineSimilarity.isFinite() || cosineSimilarity !in -1.0..1.0) {
            return Assessment(false, 0.0, null, "invalid_similarity")
        }
        if (cosineSimilarity < MIN_SIMILARITY) {
            return Assessment(false, cosineSimilarity.coerceIn(0.0, 1.0), reliability(candidate.representationId), "low_relevance")
        }

        val provenanceScore = when (candidate.source) {
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME -> 1.0
            ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION -> 0.9
            else -> 0.0
        }
        val relevance = (
            cosineSimilarity.coerceIn(0.0, 1.0) * 0.70 +
                candidate.quality * 0.20 +
                provenanceScore * 0.10
            ).coerceIn(0.0, 1.0)
        val history = outcomes[candidate.representationId].orEmpty()
        val reliability = if (history.size >= MIN_OUTCOMES_FOR_RELIABILITY) {
            history.map { (it.reward + 1.0) / 2.0 }.average()
        } else null
        val score = if (reliability == null) relevance else relevance * 0.75 + reliability * 0.25
        val applicable = score >= MIN_APPLICABILITY_SCORE &&
            (reliability == null || reliability >= MIN_OUTCOME_RELIABILITY)
        return Assessment(
            applicable = applicable,
            score = score,
            outcomeReliability = reliability,
            reason = when {
                reliability != null && reliability < MIN_OUTCOME_RELIABILITY -> "poor_verified_outcomes"
                applicable -> "relevant_and_supported"
                else -> "insufficient_applicability_score"
            },
        )
    }

    /**
     * Records an outcome only when it comes from an independently verified
     * external result. Generated text and implicit user behavior are not labels.
     */
    @Synchronized
    fun recordVerifiedOutcome(
        representationId: String,
        reward: Double,
        source: ANS100AdaptiveLearningCycle.EvidenceSource,
        evidenceRef: String,
    ): Boolean = recordVerifiedOutcomes(
        listOf(representationId), reward, source, evidenceRef,
    ) == 1

    /**
     * Atomically attributes one independently verified task result to the exact
     * transferred examples used by that task's response.
     */
    @Synchronized
    fun recordVerifiedOutcomes(
        representationIds: Collection<String>,
        reward: Double,
        source: ANS100AdaptiveLearningCycle.EvidenceSource,
        evidenceRef: String,
    ): Int {
        require(representationIds.size in 1..MAX_ATTRIBUTED_REPRESENTATIONS)
        require(representationIds.all { it.matches(ID_PATTERN) })
        require(reward.isFinite() && reward in -1.0..1.0)
        require(evidenceRef.isNotBlank() && evidenceRef.length <= 128)
        if (source != ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME) return 0

        val ids = representationIds.distinct()
        val accepted = ids.filter { id ->
            outcomes[id].orEmpty().none { it.evidenceRef == evidenceRef }
        }
        if (accepted.isEmpty()) return 0

        val previousState = outcomes.mapValues { (_, entries) -> entries.toList() }
        accepted.forEach { id ->
            val history = outcomes.getOrPut(id) { mutableListOf() }
            history += Outcome(reward, evidenceRef)
            while (history.size > MAX_OUTCOMES_PER_REPRESENTATION) history.removeAt(0)
        }
        while (outcomes.size > MAX_TRACKED_REPRESENTATIONS) outcomes.remove(outcomes.keys.first())
        try {
            onChanged(snapshot())
        } catch (error: Exception) {
            outcomes.clear()
            previousState.forEach { (id, entries) -> outcomes[id] = entries.toMutableList() }
            throw error
        }
        return accepted.size
    }

    @Synchronized
    fun outcomeCount(representationId: String): Int = outcomes[representationId]?.size ?: 0

    @Synchronized
    fun snapshot(): List<ANS100TransferOutcomeRecord> = outcomes.flatMap { (id, history) ->
        history.map { ANS100TransferOutcomeRecord(id, it.reward, it.evidenceRef) }
    }

    private fun isValidRecord(record: ANS100TransferOutcomeRecord): Boolean =
        record.representationId.matches(ID_PATTERN) &&
            record.reward.isFinite() && record.reward in -1.0..1.0 &&
            record.evidenceRef.isNotBlank() && record.evidenceRef.length <= 128

    private fun reliability(representationId: String): Double? {
        val history = outcomes[representationId].orEmpty()
        return if (history.size >= MIN_OUTCOMES_FOR_RELIABILITY) {
            history.map { (it.reward + 1.0) / 2.0 }.average()
        } else null
    }

    companion object {
        const val MIN_SIMILARITY = 0.38
        const val MIN_APPLICABILITY_SCORE = 0.55
        const val MIN_OUTCOME_RELIABILITY = 0.35
        const val MIN_OUTCOMES_FOR_RELIABILITY = 3
        const val MAX_OUTCOMES_PER_REPRESENTATION = 32
        const val MAX_TRACKED_REPRESENTATIONS = 512
        const val MAX_ATTRIBUTED_REPRESENTATIONS = 8
        private val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
        private val SUPPORTED_INTENTS = setOf("question", "explanation")
    }
}
