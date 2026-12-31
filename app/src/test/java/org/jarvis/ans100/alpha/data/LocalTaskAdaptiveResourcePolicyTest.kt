package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTaskAdaptiveResourcePolicyTest {
    @Test
    fun executorHistoryRanksReliableFastFallbackAheadOfFailedSlowOne() {
        val tracker = LocalTaskExecutorPerformanceTracker()
        repeat(2) { tracker.record(LocalTaskOperation.ANALYZE, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, false, 900) }
        repeat(2) { tracker.record(LocalTaskOperation.ANALYZE, LocalTaskExecutorKind.LEXICAL_ANALYZER, true, 15) }

        val ranked = tracker.rank(
            LocalTaskOperation.ANALYZE,
            listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, LocalTaskExecutorKind.LEXICAL_ANALYZER),
        )

        assertEquals(
            listOf(LocalTaskExecutorKind.LEXICAL_ANALYZER, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT),
            ranked,
        )
        val health = tracker.snapshot(LocalTaskOperation.ANALYZE).associateBy { it.executor }
        assertEquals(2, health.getValue(LocalTaskExecutorKind.LEXICAL_ANALYZER).successes)
        assertEquals(2, health.getValue(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT).failures)
    }

    @Test
    fun strategyHistoryIsScopedToOperation() {
        val tracker = LocalTaskExecutorPerformanceTracker()
        repeat(4) {
            tracker.record(LocalTaskOperation.ANALYZE, LocalTaskExecutorKind.LEXICAL_ANALYZER, true, 10)
        }
        tracker.record(LocalTaskOperation.SEARCH, LocalTaskExecutorKind.LEXICAL_ANALYZER, false, 50)

        val analyze = tracker.snapshot(LocalTaskOperation.ANALYZE).single()
        val search = tracker.snapshot(LocalTaskOperation.SEARCH).single()
        assertEquals(4, analyze.successes)
        assertEquals(1, search.failures)
        assertEquals(LocalTaskStrategyTrend.INSUFFICIENT_DATA, search.trend)
    }

    @Test
    fun repeatedExecutorFailuresDemoteStrategyAndSuccessClearsFailureStreak() {
        val tracker = LocalTaskExecutorPerformanceTracker()
        repeat(2) {
            tracker.record(LocalTaskOperation.ANALYZE, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, false, 700)
        }

        val beforeRecovery = tracker.snapshot(LocalTaskOperation.ANALYZE).single()
        assertEquals(2, beforeRecovery.consecutiveFailures)
        val ranked = tracker.rank(
            LocalTaskOperation.ANALYZE,
            listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, LocalTaskExecutorKind.LEXICAL_ANALYZER),
        )
        assertEquals(LocalTaskExecutorKind.LEXICAL_ANALYZER, ranked.first())

        tracker.record(LocalTaskOperation.ANALYZE, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, true, 30)
        val afterRecovery = tracker.snapshot(LocalTaskOperation.ANALYZE).single()
        assertEquals(0, afterRecovery.consecutiveFailures)
        assertEquals(1, afterRecovery.successes)
        assertEquals(2, afterRecovery.failures)
    }

    @Test
    fun detectsDegradingRecentWindowAndFallsBackToLongRunScore() {
        val tracker = LocalTaskExecutorPerformanceTracker(recentWindowSize = 8)
        repeat(8) {
            tracker.record(LocalTaskOperation.ANALYZE, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, true, 20)
        }
        repeat(4) {
            tracker.record(LocalTaskOperation.ANALYZE, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, false, 20)
        }

        val health = tracker.snapshot(LocalTaskOperation.ANALYZE).single()
        assertEquals(LocalTaskStrategyTrend.DEGRADING, health.trend)
        assertEquals(4, health.recentAttempts)
        assertTrue(health.recentSuccessRate < 1.0)
        // The degrading short window is detected; ranking remains based on the
        // long-run score rather than overreacting to a short burst.
        assertEquals(
            LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT,
            tracker.rank(
                LocalTaskOperation.ANALYZE,
                listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT),
            ).single(),
        )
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
