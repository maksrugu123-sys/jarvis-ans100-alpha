package org.jarvis.ans100.alpha.data

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class LocalTaskExecutorHealth(
    val executor: LocalTaskExecutorKind,
    val attempts: Int,
    val successes: Int,
    val failures: Int,
    val averageDurationMs: Long,
    val consecutiveFailures: Int = 0,
) {
    val successRate: Double
        get() = if (attempts == 0) 0.0 else successes.toDouble() / attempts
}

/**
 * Bounded, process-local executor telemetry. It measures local completion status
 * and latency only; it is not a truth/quality oracle for generated content.
 */
class LocalTaskExecutorPerformanceTracker(
    private val maxExecutors: Int = LocalTaskExecutorKind.entries.size,
) {
    private data class MutableHealth(
        var attempts: Int = 0,
        var successes: Int = 0,
        var failures: Int = 0,
        var consecutiveFailures: Int = 0,
        var averageDurationMs: Double = 0.0,
    )

    private val stats = ConcurrentHashMap<LocalTaskExecutorKind, MutableHealth>()

    init {
        require(maxExecutors in 1..LocalTaskExecutorKind.entries.size)
    }

    fun record(executor: LocalTaskExecutorKind, succeeded: Boolean, durationMs: Long) {
        if (executor == LocalTaskExecutorKind.UNSUPPORTED) return
        val state = stats.computeIfAbsent(executor) { MutableHealth() }
        synchronized(state) {
            state.attempts += 1
            if (succeeded) {
                state.successes += 1
                state.consecutiveFailures = 0
            } else {
                state.failures += 1
                state.consecutiveFailures += 1
            }
            val sample = durationMs.coerceAtLeast(0).toDouble()
            state.averageDurationMs = if (state.attempts == 1) sample
                else state.averageDurationMs * 0.8 + sample * 0.2
        }
        // Keep only the known bounded executor catalogue; no user/task text is stored.
        if (stats.size > maxExecutors) {
            stats.keys.filter { it !in LocalTaskExecutorKind.entries.take(maxExecutors) }
                .forEach { key -> stats.remove(key) }
        }
    }

    fun snapshot(): List<LocalTaskExecutorHealth> =
        stats.entries.map { (executor, state) ->
            synchronized(state) {
                LocalTaskExecutorHealth(
                    executor = executor,
                    attempts = state.attempts,
                    successes = state.successes,
                    failures = state.failures,
                    averageDurationMs = state.averageDurationMs.toLong(),
                    consecutiveFailures = state.consecutiveFailures,
                )
            }
        }.sortedBy { it.executor.name }

    /** Ranks available alternatives by observed success and latency, stably on ties. */
    fun rank(candidates: List<LocalTaskExecutorKind>): List<LocalTaskExecutorKind> {
        val healthByExecutor = snapshot().associateBy { it.executor }
        return candidates.withIndex().sortedWith(
            compareByDescending<IndexedValue<LocalTaskExecutorKind>> { item ->
                healthByExecutor[item.value]?.let { health ->
                    val baseScore = health.successRate * 0.8 +
                        (1.0 / (1.0 + health.averageDurationMs / 250.0)) * 0.2
                    // Repeated failures temporarily demote a strategy when alternatives exist.
                    baseScore - health.consecutiveFailures.coerceAtMost(3) * 0.12
                } ?: 0.5
            }.thenBy { it.index },
        ).map { it.value }
    }
}

/**
 * Conservative task-count scheduler. Starts at one worker, expands only after
 * repeated healthy batches, and contracts immediately after any failed batch.
 */
class LocalTaskAdaptiveResourcePolicy(
    private val maxConcurrentTasks: Int = 2,
) {
    private val healthyBatches = AtomicInteger(0)
    private val currentBudget = AtomicInteger(minOf(2, maxConcurrentTasks))

    init {
        require(maxConcurrentTasks in 1..4)
    }

    fun currentConcurrencyBudget(): Int = currentBudget.get().coerceIn(1, maxConcurrentTasks)

    fun recordBatch(succeeded: Boolean) {
        if (!succeeded) {
            healthyBatches.set(0)
            currentBudget.set(1)
            return
        }
        val healthy = healthyBatches.incrementAndGet()
        if (healthy >= 2) currentBudget.set(minOf(2, maxConcurrentTasks))
        if (healthy >= 4) currentBudget.set(maxConcurrentTasks)
    }
}


/**
 * Shared in-memory strategy history for the lifetime of the Android process.
 * It remembers only bounded aggregate executor outcomes, never user content.
 */
object LocalTaskStrategyLearning {
    val performanceTracker = LocalTaskExecutorPerformanceTracker()
}
