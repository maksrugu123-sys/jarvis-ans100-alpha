package org.jarvis.ans100.alpha.data

import android.app.ActivityManager
import android.content.Context
import android.content.Context.ACTIVITY_SERVICE

/**
 * Reports device memory information without imposing an artificial ceiling
 * on the user-selected ANS hot-set target. Android remains responsible for
 * process-level memory enforcement; the cache grows on demand.
 */
data class AndroidNeuronRamProfile(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val appMemoryClassMb: Int,
    val maximumBudgetMb: Int,
) {
    val summary: String
        get() = "RAM устройства: " +
            String.format(java.util.Locale.ROOT, "%.1f", totalRamMb / 1024.0) +
            " ГБ · свободно при запуске: ${availableRamMb} МБ · класс памяти приложения: ${appMemoryClassMb} МБ"
}

object AndroidNeuronRamBudgetPolicy {
    fun inspect(context: Context): AndroidNeuronRamProfile {
        val manager = context.applicationContext.getSystemService(ACTIVITY_SERVICE) as? ActivityManager
            ?: return profileFromMeasurements(0L, 0L, 16)
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return profileFromMeasurements(
            totalRamBytes = info.totalMem,
            availableRamBytes = info.availMem,
            appMemoryClassMb = manager.memoryClass.coerceAtLeast(16),
        )
    }

    internal fun profileFromMeasurements(
        totalRamBytes: Long,
        availableRamBytes: Long,
        appMemoryClassMb: Int,
    ): AndroidNeuronRamProfile {
        val totalMb = (totalRamBytes.coerceAtLeast(0L) / (1024L * 1024L)).coerceAtLeast(1L)
        val availableMb = (availableRamBytes.coerceAtLeast(0L) / (1024L * 1024L)).coerceAtLeast(1L)
        return AndroidNeuronRamProfile(
            totalRamMb = totalMb,
            availableRamMb = availableMb,
            appMemoryClassMb = appMemoryClassMb.coerceAtLeast(16),
            maximumBudgetMb = AndroidNeuronRamBudgetPreferences.ALLOWED_BUDGETS_MB.last(),
        )
    }
}
