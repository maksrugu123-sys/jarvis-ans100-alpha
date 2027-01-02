package org.jarvis.ans100.alpha

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class CpuCoreUsage(val core: Int, val percent: Double?)

data class AndroidSystemResourceSnapshot(
    val sampledAtMs: Long,
    val cpuTotalPercent: Double?,
    val cpuCores: List<CpuCoreUsage>,
    val appCpuPercentOfDevice: Double?,
    val appCpuPercentOfOneCore: Double?,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val appPssBytes: Long,
    val javaHeapUsedBytes: Long,
    val javaHeapMaxBytes: Long,
    val threadCount: Int,
    val coreCount: Int,
)

object AndroidSystemResourceMonitor {
    private data class CpuCounters(val total: Long, val idle: Long)
    private data class CpuSample(val aggregate: CpuCounters?, val cores: List<CpuCounters>)

    private var previousCpu: CpuSample? = null
    private var previousAppCpuMs: Long? = null
    private var previousElapsedMs: Long? = null

    suspend fun read(context: Context): AndroidSystemResourceSnapshot = withContext(Dispatchers.IO) {
        val now = SystemClock.elapsedRealtime()
        val currentCpu = readCpuCounters()
        val processCpuMs = Process.getElapsedCpuTime()
        val previous = previousCpu
        val previousProcessCpu = previousAppCpuMs
        val previousTime = previousElapsedMs
        val elapsed = previousTime?.let { (now - it).coerceAtLeast(1L) }

        val aggregateUsage = currentCpu.aggregate?.let { current ->
            previous?.aggregate?.let { old -> calculateUsage(old, current) }
        }
        val coreUsage = currentCpu.cores.mapIndexed { index, current ->
            val old = previous?.cores?.getOrNull(index)
            CpuCoreUsage(index, old?.let { calculateUsage(it, current) })
        }
        val appCpuMs = if (previousProcessCpu != null) (processCpuMs - previousProcessCpu).coerceAtLeast(0L) else null
        val oneCorePercent = if (elapsed != null && appCpuMs != null) {
            (appCpuMs.toDouble() / elapsed.toDouble() * 100.0).coerceIn(0.0, 100.0 * Runtime.getRuntime().availableProcessors())
        } else null
        val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val devicePercent = oneCorePercent?.div(coreCount)?.coerceIn(0.0, 100.0)

        previousCpu = currentCpu
        previousAppCpuMs = processCpuMs
        previousElapsedMs = now

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memory)
        val appMemory = Debug.MemoryInfo()
        Debug.getMemoryInfo(appMemory)
        val heap = Runtime.getRuntime()

        AndroidSystemResourceSnapshot(
            sampledAtMs = now,
            cpuTotalPercent = aggregateUsage,
            cpuCores = coreUsage,
            appCpuPercentOfDevice = devicePercent,
            appCpuPercentOfOneCore = oneCorePercent,
            totalRamBytes = memory.totalMem.coerceAtLeast(0L),
            availableRamBytes = memory.availMem.coerceAtLeast(0L),
            appPssBytes = appMemory.totalPss.toLong() * 1024L,
            javaHeapUsedBytes = (heap.totalMemory() - heap.freeMemory()).coerceAtLeast(0L),
            javaHeapMaxBytes = heap.maxMemory().coerceAtLeast(0L),
            threadCount = Thread.getAllStackTraces().size,
            coreCount = coreCount,
        )
    }

    private fun readCpuCounters(): CpuSample {
        val lines = runCatching { File("/proc/stat").readLines() }.getOrDefault(emptyList())
        val parsed = lines.mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            val label = parts.firstOrNull() ?: return@mapNotNull null
            if (label != "cpu" && !label.matches(Regex("cpu\\d+"))) return@mapNotNull null
            val values = parts.drop(1).mapNotNull { it.toLongOrNull() }
            if (values.size < 4) return@mapNotNull null
            val idle = values.getOrElse(3) { 0L } + values.getOrElse(4) { 0L }
            CpuCounters(values.take(8).sum(), idle)
        }
        return CpuSample(parsed.firstOrNull(), parsed.drop(1))
    }

    private fun calculateUsage(old: CpuCounters, current: CpuCounters): Double? {
        val totalDelta = current.total - old.total
        val idleDelta = current.idle - old.idle
        if (totalDelta <= 0L || idleDelta < 0L) return null
        return ((totalDelta - idleDelta).toDouble() / totalDelta.toDouble() * 100.0)
            .coerceIn(0.0, 100.0)
    }
}
