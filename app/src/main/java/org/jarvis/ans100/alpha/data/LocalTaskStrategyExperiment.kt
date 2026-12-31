package org.jarvis.ans100.alpha.data

/**
 * C17.11: bounded strategy experiments over already-registered local executors.
 * A proposal is metadata only; it cannot create code, grant capabilities, or invoke tools.
 */
data class LocalTaskStrategyCandidate(
    val id: String,
    val operation: LocalTaskOperation,
    val executor: LocalTaskExecutorKind,
    val description: String,
)

data class LocalTaskStrategyTrial(
    val taskId: String,
    val baselineSucceeded: Boolean,
    val candidateSucceeded: Boolean,
    /** True only when a separate benchmark oracle checked this exact paired trial. */
    val independentlyVerified: Boolean,
)

enum class LocalTaskStrategyDecision { INSUFFICIENT_EVIDENCE, REJECTED, PROMOTED, KEPT_BASELINE, ROLLED_BACK }

data class LocalTaskStrategyExperimentReport(
    val candidateId: String,
    val decision: LocalTaskStrategyDecision,
    val verifiedTrials: Int,
    val baselineSuccessRate: Double,
    val candidateSuccessRate: Double,
    val improvement: Double,
    val explanation: String,
)

/**
 * Proposes alternatives from the fixed capability catalogue and compares them on
 * identical held-out task IDs. Only oracle-verified paired observations count.
 * Promotion is an in-memory routing preference, not learned model weights.
 */
class LocalTaskStrategyExperiment(
    private val minimumVerifiedTrials: Int = 4,
    private val minimumImprovement: Double = 0.10,
) {
    private val promoted = HashMap<LocalTaskOperation, LocalTaskExecutorKind>()

    init {
        require(minimumVerifiedTrials in 2..64)
        require(minimumImprovement in 0.0..1.0)
    }

    fun propose(
        operation: LocalTaskOperation,
        registeredExecutors: List<LocalTaskExecutorKind>,
    ): List<LocalTaskStrategyCandidate> =
        registeredExecutors.distinct()
            .filter { it != LocalTaskExecutorKind.UNSUPPORTED }
            .map { executor ->
                LocalTaskStrategyCandidate(
                    id = "${operation.name.lowercase()}_${executor.name.lowercase()}_v1",
                    operation = operation,
                    executor = executor,
                    description = "Try the registered $executor executor for $operation; no new capability is created.",
                )
            }

    fun preferredExecutor(operation: LocalTaskOperation): LocalTaskExecutorKind? = promoted[operation]

    fun evaluate(
        candidate: LocalTaskStrategyCandidate,
        trials: List<LocalTaskStrategyTrial>,
    ): LocalTaskStrategyExperimentReport {
        val paired = trials.asSequence()
            .filter { it.independentlyVerified && it.taskId.isNotBlank() }
            .distinctBy { it.taskId }
            .toList()
        if (paired.size < minimumVerifiedTrials) {
            return report(candidate, LocalTaskStrategyDecision.INSUFFICIENT_EVIDENCE, paired,
                "Not enough independently verified paired held-out trials; baseline remains active.")
        }
        val baselineRate = paired.count { it.baselineSucceeded }.toDouble() / paired.size
        val candidateRate = paired.count { it.candidateSucceeded }.toDouble() / paired.size
        val improvement = candidateRate - baselineRate
        val previous = promoted[candidate.operation]
        val decision = when {
            improvement >= minimumImprovement -> {
                promoted[candidate.operation] = candidate.executor
                LocalTaskStrategyDecision.PROMOTED
            }
            previous == candidate.executor && improvement < 0.0 -> {
                promoted.remove(candidate.operation)
                LocalTaskStrategyDecision.ROLLED_BACK
            }
            else -> LocalTaskStrategyDecision.KEPT_BASELINE
        }
        return LocalTaskStrategyExperimentReport(
            candidate.id, decision, paired.size, baselineRate, candidateRate, improvement,
            when (decision) {
                LocalTaskStrategyDecision.PROMOTED -> "Candidate beat the baseline on the same verified held-out tasks and was promoted for this process."
                LocalTaskStrategyDecision.ROLLED_BACK -> "Previously promoted strategy regressed against the baseline and was rolled back."
                else -> "Candidate did not meet the required improvement margin; baseline remains active."
            },
        )
    }

    private fun report(
        candidate: LocalTaskStrategyCandidate,
        decision: LocalTaskStrategyDecision,
        trials: List<LocalTaskStrategyTrial>,
        explanation: String,
    ) = LocalTaskStrategyExperimentReport(
        candidate.id, decision, trials.size, 0.0, 0.0, 0.0, explanation,
    )
}
