package org.jarvis.ans100.alpha.data

/**
 * Correlates a response's exact transferred-example provenance with one task result.
 *
 * A verifier is a trusted integration supplied by a task executor. The ledger
 * never treats a raw tool response, a generated answer, or a status string as
 * verified evidence on its own.
 */
class ANS100TransferOutcomeAttribution(
    private val evaluator: ANS100TransferApplicabilityEvaluator,
    private val maxPendingTasks: Int = DEFAULT_MAX_PENDING_TASKS,
) {
    data class RawTaskOutcome(
        val taskId: String,
        val evidenceRef: String,
        val reward: Double,
        val observedAnswer: String = "",
    )

    data class VerifiedTaskOutcome internal constructor(
        val taskId: String,
        val evidenceRef: String,
        val reward: Double,
        val verifierId: String,
    )

    interface IndependentVerifier {
        /** Return null unless the task result has been independently checked. */
        fun verify(outcome: RawTaskOutcome): VerifiedTaskOutcome?
    }

    private data class ResponseUse(
        val representationIds: List<String>,
    )

    private val pending = LinkedHashMap<String, ResponseUse>()

    init {
        require(maxPendingTasks in 1..MAX_PENDING_TASKS_LIMIT)
    }

    /** Binds only IDs actually recorded by the response generator's trace. */
    @Synchronized
    fun bindResponse(taskId: String, usedRepresentationIds: Collection<String>): Boolean {
        if (!taskId.matches(TASK_ID_PATTERN)) return false
        if (usedRepresentationIds.isEmpty() ||
            usedRepresentationIds.size > ANS100TransferApplicabilityEvaluator.MAX_ATTRIBUTED_REPRESENTATIONS
        ) return false
        if (usedRepresentationIds.any { !it.matches(REPRESENTATION_ID_PATTERN) }) return false
        if (taskId in pending) return false

        pending[taskId] = ResponseUse(usedRepresentationIds.distinct())
        while (pending.size > maxPendingTasks) pending.remove(pending.keys.first())
        return true
    }

    /**
     * A result can affect only the IDs bound to the same task ID, and only after
     * the injected independent verifier returns a matching verified record.
     */
    @Synchronized
    fun recordVerifiedOutcome(
        rawOutcome: RawTaskOutcome,
        verifier: IndependentVerifier,
    ): Boolean {
        if (!rawOutcome.taskId.matches(TASK_ID_PATTERN) ||
            !rawOutcome.evidenceRef.matches(EVIDENCE_REF_PATTERN) ||
            !rawOutcome.reward.isFinite() || rawOutcome.reward !in -1.0..1.0
        ) return false

        val responseUse = pending[rawOutcome.taskId] ?: return false
        val verified = verifier.verify(rawOutcome) ?: return false
        if (verified.taskId != rawOutcome.taskId ||
            verified.evidenceRef != rawOutcome.evidenceRef ||
            verified.reward != rawOutcome.reward ||
            !verified.verifierId.matches(VERIFIER_ID_PATTERN)
        ) return false

        val recorded = evaluator.recordVerifiedOutcomes(
            representationIds = responseUse.representationIds,
            reward = verified.reward,
            source = ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
            evidenceRef = verified.evidenceRef,
        )
        // Consume the correlation after a successful call, including a duplicate
        // evidence result. On persistence exceptions the binding remains retryable.
        pending.remove(rawOutcome.taskId)
        return recorded == responseUse.representationIds.distinct().size
    }

    @Synchronized
    fun pendingTaskCount(): Int = pending.size

    companion object {
        const val DEFAULT_MAX_PENDING_TASKS = 256
        const val MAX_PENDING_TASKS_LIMIT = 2_048
        private val TASK_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
        private val REPRESENTATION_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
        private val EVIDENCE_REF_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}$")
        private val VERIFIER_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,63}$")
    }
}
