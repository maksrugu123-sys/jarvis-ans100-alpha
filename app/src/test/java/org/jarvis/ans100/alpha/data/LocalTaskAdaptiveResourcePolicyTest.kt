package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTaskAdaptiveResourcePolicyTest {
    @Test
    fun executorHistoryRanksReliableFastFallbackAheadOfFailedSlowOne() {
        val tracker = LocalTaskExecutorPerformanceTracker()
        tracker.record(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, succeeded = false, durationMs = 900)
        tracker.record(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, succeeded = false, durationMs = 700)
        tracker.record(LocalTaskExecutorKind.LEXICAL_ANALYZER, succeeded = true, durationMs = 15)
        tracker.record(LocalTaskExecutorKind.LEXICAL_ANALYZER, succeeded = true, durationMs = 20)

        val ranked = tracker.rank(
            listOf(
                LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT,
                LocalTaskExecutorKind.LEXICAL_ANALYZER,
            ),
        )

        assertEquals(
            listOf(LocalTaskExecutorKind.LEXICAL_ANALYZER, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT),
            ranked,
        )
        val health = tracker.snapshot().associateBy { it.executor }
        assertEquals(2, health.getValue(LocalTaskExecutorKind.LEXICAL_ANALYZER).successes)
        assertEquals(2, health.getValue(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT).failures)
    }


    @Test
    fun repeatedExecutorFailuresDemoteStrategyAndSuccessClearsFailureStreak() {
        val tracker = LocalTaskExecutorPerformanceTracker()
        tracker.record(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, succeeded = false, durationMs = 700)
        tracker.record(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, succeeded = false, durationMs = 700)

        val beforeRecovery = tracker.snapshot().single()
        assertEquals(2, beforeRecovery.consecutiveFailures)

        val ranked = tracker.rank(
            listOf(
                LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT,
                LocalTaskExecutorKind.LEXICAL_ANALYZER,
            ),
        )
        assertEquals(LocalTaskExecutorKind.LEXICAL_ANALYZER, ranked.first())

        tracker.record(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, succeeded = true, durationMs = 30)
        val afterRecovery = tracker.snapshot().single()
        assertEquals(0, afterRecovery.consecutiveFailures)
        assertEquals(1, afterRecovery.successes)
        assertEquals(2, afterRecovery.failures)
    }

    @Test
    fun schedulerContractsImmediatelyAfterFailedBatchAndRecoversGradually() {
        val policy = LocalTaskAdaptiveResourcePolicy(maxConcurrentTasks = 4)
        assertEquals(2, policy.currentConcurrencyBudget())

        policy.recordBatch(succeeded = false)
        assertEquals(1, policy.currentConcurrencyBudget())

        policy.recordBatch(succeeded = true)
        assertEquals(1, policy.currentConcurrencyBudget())
        policy.recordBatch(succeeded = true)
        assertEquals(2, policy.currentConcurrencyBudget())
        policy.recordBatch(succeeded = true)
        assertEquals(2, policy.currentConcurrencyBudget())
        policy.recordBatch(succeeded = true)
        assertEquals(4, policy.currentConcurrencyBudget())
    }

    @Test
    fun configuredSchedulerNeverExceedsMaximum() {
        val policy = LocalTaskAdaptiveResourcePolicy(maxConcurrentTasks = 1)
        repeat(10) { policy.recordBatch(succeeded = true) }

        assertEquals(1, policy.currentConcurrencyBudget())
        assertTrue(policy.currentConcurrencyBudget() <= 1)
    }
}
