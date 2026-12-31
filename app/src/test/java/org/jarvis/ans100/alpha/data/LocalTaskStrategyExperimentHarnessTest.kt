package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class LocalTaskStrategyExperimentHarnessTest {
    private val baselineExecutor = LocalTaskExecutorKind.LEXICAL_ANALYZER
    private val candidateExecutor = LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT

    private fun candidate(experiment: LocalTaskStrategyExperiment) =
        experiment.propose(LocalTaskOperation.ANALYZE, listOf(baselineExecutor, candidateExecutor))
            .single { it.executor == candidateExecutor }

    @Test
    fun pairedOracleVerifiedTrialsCanPromoteRegisteredCandidate() {
        val experiment = LocalTaskStrategyExperiment(minimumVerifiedTrials = 4, minimumImprovement = 0.1)
        val harness = LocalTaskStrategyExperimentHarness(experiment)
        val cases = (1..4).map { LocalTaskStrategyExperimentHarness.HeldOutCase("case-$it", "input-$it") }
        val report = harness.runPaired(
            candidate = candidate(experiment),
            registeredExecutors = listOf(baselineExecutor, candidateExecutor),
            cases = cases,
            baseline = { _, _ -> "baseline" },
            candidateRun = { _, _ -> "candidate" },
            independentlyScore = { _, _, output -> output == "candidate" },
        )
        assertEquals(4, report.independentlyScoredPairs)
        assertEquals(LocalTaskStrategyDecision.PROMOTED, report.experimentReport.decision)
        assertEquals(candidateExecutor, experiment.preferredExecutor(LocalTaskOperation.ANALYZE))
    }

    @Test
    fun unscorablePairDoesNotCountTowardPromotion() {
        val experiment = LocalTaskStrategyExperiment(minimumVerifiedTrials = 4, minimumImprovement = 0.1)
        val harness = LocalTaskStrategyExperimentHarness(experiment)
        val cases = (1..4).map { LocalTaskStrategyExperimentHarness.HeldOutCase("case-$it", "input-$it") }
        val report = harness.runPaired(
            candidate = candidate(experiment),
            registeredExecutors = listOf(baselineExecutor, candidateExecutor),
            cases = cases,
            baseline = { _, _ -> "baseline" },
            candidateRun = { _, _ -> "candidate" },
            independentlyScore = { taskId, _, output ->
                if (taskId == "case-4") null else output == "candidate"
            },
        )
        assertEquals(3, report.independentlyScoredPairs)
        assertEquals(1, report.rejectedUnscorablePairs)
        assertEquals(LocalTaskStrategyDecision.INSUFFICIENT_EVIDENCE, report.experimentReport.decision)
        assertNull(experiment.preferredExecutor(LocalTaskOperation.ANALYZE))
    }

    @Test(expected = IllegalArgumentException::class)
    fun candidateOutsideRegisteredAllowlistIsRejected() {
        val experiment = LocalTaskStrategyExperiment()
        val harness = LocalTaskStrategyExperimentHarness(experiment)
        harness.runPaired(
            candidate = candidate(experiment),
            registeredExecutors = listOf(baselineExecutor),
            cases = listOf(LocalTaskStrategyExperimentHarness.HeldOutCase("case-1", "input")),
            baseline = { _, _ -> "x" },
            candidateRun = { _, _ -> "y" },
            independentlyScore = { _, _, _ -> true },
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateTaskIdsAreRejected() {
        val experiment = LocalTaskStrategyExperiment()
        val harness = LocalTaskStrategyExperimentHarness(experiment)
        harness.runPaired(
            candidate = candidate(experiment),
            registeredExecutors = listOf(baselineExecutor, candidateExecutor),
            cases = listOf(
                LocalTaskStrategyExperimentHarness.HeldOutCase("same", "one"),
                LocalTaskStrategyExperimentHarness.HeldOutCase("same", "two"),
            ),
            baseline = { _, _ -> "x" },
            candidateRun = { _, _ -> "y" },
            independentlyScore = { _, _, _ -> true },
        )
    }
}
