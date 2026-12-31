package org.jarvis.ans100.alpha.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTaskParallelBatchRunnerTest {
    @Test
    fun executesIndependentItemsConcurrentlyAndPreservesInputOrder() {
        val runner = LocalTaskParallelBatchRunner(maxConcurrentTasks = 2)
        val bothStarted = CountDownLatch(2)

        val result = runner.execute(listOf("first", "second")) { item ->
            bothStarted.countDown()
            check(bothStarted.await(2, TimeUnit.SECONDS)) {
                "Independent tasks did not overlap on separate workers"
            }
            item.uppercase()
        }

        assertEquals(listOf("FIRST", "SECOND"), result.results)
        assertTrue(result.maxObservedParallelism >= 2)
    }

    @Test
    fun neverExceedsConfiguredWorkerBudget() {
        val result = LocalTaskParallelBatchRunner(maxConcurrentTasks = 2)
            .execute((1..8).toList()) { it * 2 }

        assertEquals((1..8).map { it * 2 }, result.results)
        assertTrue(result.maxObservedParallelism in 1..2)
    }

    @Test
    fun emptyBatchDoesNotCreateWorkers() {
        val result = LocalTaskParallelBatchRunner().execute(emptyList<Int>()) { it }

        assertTrue(result.results.isEmpty())
        assertEquals(0, result.maxObservedParallelism)
    }
}
