package org.jarvis.ans100.alpha.data

import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class LocalTaskStrategyTrend { INSUFFICIENT_DATA, IMPROVING, DEGRADING, STABLE }

data class LocalTaskExecutorHealth(
    val operation: LocalTaskOperation,
    val executor: LocalTaskExecutorKind,
    val attempts: Int,
    val successes: Int,
    val failures: Int,
    val averageDurationMs: Long,
    val consecutiveFailures: Int = 0,
    val recentAttempts: Int = 0,
    val recentSuccessRate: Double = 0.0,
    val trend: LocalTaskStrategyTrend = LocalTaskStrategyTrend.INSUFFICIENT_DATA,
) {
    val successRate: Double
        get() = if (attempts == 0) 0.0 else successes.toDouble() / attempts
}

/**
 * Bounded process-local strategy history, scoped by operation and executor.
 * Recent outcomes are compared with the earlier window; this is execution telemetry,
 * not a truth/quality oracle for generated content.
 */
class LocalTaskExecutorPerformanceTracker(
    private val recentWindowSize: Int = 16,
) {
    private data class MutableHealth(
        var attempts: Int = 0,
        var successes: Int = 0,
        var failures: Int = 0,
        var consecutiveFailures: Int = 0,
        var averageDurationMs: Double = 0.0,
        val recent: ArrayDeque<Boolean> = ArrayDeque(),
        val previous: ArrayDeque<Boolean> = ArrayDeque(),
    )

    private val stats = ConcurrentHashMap<Pair<LocalTaskOperation, LocalTaskExecutorKind>, MutableHealth>()

    init {
        require(recentWindowSize in 4..64)
    }

    fun record(
        operation: LocalTaskOperation,
        executor: LocalTaskExecutorKind,
        succeeded: Boolean,
        durationMs: Long,
    ) {
        if (executor == LocalTaskExecutorKind.UNSUPPORTED) return
        val state = stats.computeIfAbsent(operation to executor) { MutableHealth() }
        synchronized(state) {
            state.attempts += 1
            if (succeeded) {
                state.successes += 1
                state.consecutiveFailures = 0
            } else {
                state.failures += 1
                state.consecutiveFailures += 1
            }
            if (state.recent.size == recentWindowSize) {
                state.previous.addLast(state.recent.removeFirst())
                while (state.previous.size > recentWindowSize) state.previous.removeFirst()
            }
            state.recent.addLast(succeeded)
            val sample = durationMs.coerceAtLeast(0).toDouble()
            state.averageDurationMs = if (state.attempts == 1) sample
                else state.averageDurationMs * 0.8 + sample * 0.2
        }
    }

    fun snapshot(operation: LocalTaskOperation? = null): List<LocalTaskExecutorHealth> =
        stats.entries.mapNotNull { (key, state) ->
            if (operation != null && key.first != operation) return@mapNotNull null
            synchronized(state) {
                val recentRate = state.recent.takeIf { it.isNotEmpty() }
                    ?.count { it }.let { count ->
                        if (count == null) 0.0 else count.toDouble() / state.recent.size
                    }
                val previousRate = state.previous.takeIf { it.size >= 4 }
                    ?.let { values -> values.count { it }.toDouble() / values.size }
                val trend = if (previousRate == null || state.recent.size < 4) {
                    LocalTaskStrategyTrend.INSUFFICIENT_DATA
                } else when {
                    recentRate > previousRate + 0.15 -> LocalTaskStrategyTrend.IMPROVING
                    recentRate < previousRate - 0.15 -> LocalTaskStrategyTrend.DEGRADING
                    else -> LocalTaskStrategyTrend.STABLE
                }
                LocalTaskExecutorHealth(
                    operation = key.first,
                    executor = key.second,
                    attempts = state.attempts,
                    successes = state.successes,
                    failures = state.failures,
                    averageDurationMs = state.averageDurationMs.toLong(),
                    consecutiveFailures = state.consecutiveFailures,
                    recentAttempts = state.recent.size,
                    recentSuccessRate = recentRate,
                    trend = trend,
                )
            }
        }.sortedWith(compareBy<LocalTaskExecutorHealth> { it.operation.name }.thenBy { it.executor.name })

    /**
     * Ranks alternatives within the same operation. When recent results degrade
     * against the earlier window, the ranker rolls back to the long-run score
     * instead of overreacting to a short bad streak.
     */
    fun rank(
        operation: LocalTaskOperation,
        candidates: List<LocalTaskExecutorKind>,
    ): List<LocalTaskExecutorKind> {
        val healthByExecutor = snapshot(operation).associateBy { it.executor }
        return candidates.withIndex().sortedWith(
            compareByDescending<IndexedValue<LocalTaskExecutorKind>> { item ->
                healthByExecutor[item.value]?.let { health ->
                    val longRun = health.successRate * 0.8 +
                        (1.0 / (1.0 + health.averageDurationMs / 250.0)) * 0.2
                    val recentIsReliable = health.recentAttempts >= 4
                    val score = if (!recentIsReliable || health.trend == LocalTaskStrategyTrend.DEGRADING) {
                        longRun
                    } else {
                        health.recentSuccessRate * 0.5 + health.successRate * 0.3 +
                            (1.0 / (1.0 + health.averageDurationMs / 250.0)) * 0.2
                    }
                    score - health.consecutiveFailures.coerceAtMost(3) * 0.12
                } ?: 0.5
            }.thenBy { it.index },
        ).map { it.value }
    }
}

/** Conservative task-count scheduler with gradual recovery after failed batches. */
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

/** Shared aggregate strategy history for the lifetime of the Android process. */
object LocalTaskStrategyLearning {
    val performanceTracker = LocalTaskExecutorPerformanceTracker()

    @Volatile
    var experiment: LocalTaskStrategyExperiment = LocalTaskStrategyExperiment()
        private set

    @Synchronized
    fun configureExperiment(
        initialPromoted: Map<LocalTaskOperation, LocalTaskExecutorKind>,
        onPromotedChanged: (Map<LocalTaskOperation, LocalTaskExecutorKind>) -> Unit,
    ) {
        experiment = LocalTaskStrategyExperiment(
            initialPromoted = initialPromoted,
            onPromotedChanged = onPromotedChanged,
        )
    }
}
