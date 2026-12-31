package org.jarvis.ans100.alpha.data

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Result of one bounded parallel batch; result order matches input order. */
data class LocalTaskParallelBatchResult<T>(
    val results: List<T>,
    val maxObservedParallelism: Int,
)

/**
 * Executes one dependency-ready batch on a bounded worker pool.
 * No task in a batch can depend on another task in that same batch.
 */
class LocalTaskParallelBatchRunner(
    private val maxConcurrentTasks: Int = 2,
) {
    init {
        require(maxConcurrentTasks in 1..4)
    }

    fun <I, O> execute(
        items: List<I>,
        task: (I) -> O,
    ): LocalTaskParallelBatchResult<O> {
        if (items.isEmpty()) return LocalTaskParallelBatchResult(emptyList(), 0)
        val workerCount = minOf(maxConcurrentTasks, items.size)
        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val executor = Executors.newFixedThreadPool(workerCount)
        return try {
            val futures = executor.invokeAll(items.map { item ->
                Callable {
                    val current = active.incrementAndGet()
                    peak.updateAndGet { previous -> maxOf(previous, current) }
                    try {
                        task(item)
                    } finally {
                        active.decrementAndGet()
                    }
                }
            })
            LocalTaskParallelBatchResult(
                results = futures.map { it.get() },
                maxObservedParallelism = peak.get(),
            )
        } finally {
            executor.shutdownNow()
        }
    }
}
