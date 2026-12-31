package org.jarvis.ans100.alpha.data

/**
 * C17.13: runs a paired strategy trial only when an independent oracle can score
 * both outputs for the exact same bounded held-out input. Null means unscorable.
 */
class LocalTaskStrategyExperimentHarness(
    private val experiment: LocalTaskStrategyExperiment,
    private val maxCases: Int = 64,
) {
    data class HeldOutCase(val taskId: String, val input: String)

    init {
        require(maxCases in 1..64)
    }

    data class TrialRunReport(
        val experimentReport: LocalTaskStrategyExperimentReport,
        val attemptedPairs: Int,
        val independentlyScoredPairs: Int,
        val rejectedUnscorablePairs: Int,
    )

    /**
     * The oracle must return true/false only after independently checking the
     * exact output against its trusted reference; null means no valid verdict.
     * Baseline and candidate receive identical task IDs and input strings.
     */
    fun runPaired(
        candidate: LocalTaskStrategyCandidate,
        registeredExecutors: List<LocalTaskExecutorKind>,
        cases: List<HeldOutCase>,
        baseline: (taskId: String, input: String) -> String,
        candidateRun: (taskId: String, input: String) -> String,
        independentlyScore: (taskId: String, input: String, output: String) -> Boolean?,
    ): TrialRunReport {
        require(cases.isNotEmpty() && cases.size <= maxCases)
        require(cases.all { it.taskId.isNotBlank() && it.input.isNotBlank() })
        require(cases.map { it.taskId }.distinct().size == cases.size)
        require(candidate in experiment.propose(candidate.operation, registeredExecutors)) {
            "Candidate is not part of the registered executor allowlist."
        }

        val trials = ArrayList<LocalTaskStrategyTrial>(cases.size)
        var rejected = 0
        cases.forEach { item ->
            val baselineOutput = runCatching { baseline(item.taskId, item.input) }.getOrNull()
            val candidateOutput = runCatching { candidateRun(item.taskId, item.input) }.getOrNull()
            if (baselineOutput == null || candidateOutput == null) {
                rejected++
                return@forEach
            }
            val baselineVerdict = runCatching {
                independentlyScore(item.taskId, item.input, baselineOutput)
            }.getOrNull()
            val candidateVerdict = runCatching {
                independentlyScore(item.taskId, item.input, candidateOutput)
            }.getOrNull()
            if (baselineVerdict == null || candidateVerdict == null) {
                rejected++
                return@forEach
            }
            trials += LocalTaskStrategyTrial(
                taskId = item.taskId,
                baselineSucceeded = baselineVerdict,
                candidateSucceeded = candidateVerdict,
                independentlyVerified = true,
            )
        }
        val report = experiment.evaluate(candidate, trials)
        return TrialRunReport(report, cases.size, trials.size, rejected)
    }
}
