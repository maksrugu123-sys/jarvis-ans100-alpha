package org.jarvis.ans100.alpha

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun SystemStatisticsScreen(context: Context, modifier: Modifier = Modifier) {
    var snapshot by remember { mutableStateOf<AndroidSystemResourceSnapshot?>(null) }
    var readError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(context) {
        while (true) {
            runCatching { AndroidSystemResourceMonitor.read(context.applicationContext) }
                .onSuccess {
                    snapshot = it
                    readError = null
                }
                .onFailure {
                    readError = it.message ?: "Не удалось получить системную статистику."
                }
            delay(1_000L)
        }
    }

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Системная статистика", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Обновление примерно раз в секунду. Показатели снимаются с Android и процесса JARVIS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                readError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        val data = snapshot
        if (data == null) {
            item { Text("Собираю первые показатели CPU…", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            item {
                StatsCard(title = "Процессор") {
                    StatsValue("Общая загрузка CPU", percentText(data.cpuTotalPercent))
                    StatsValue("JARVIS — доля всего CPU", percentText(data.appCpuPercentOfDevice))
                    StatsValue("JARVIS — эквивалент одного ядра", percentText(data.appCpuPercentOfOneCore))
                    StatsValue("Доступные ядра", data.coreCount.toString())
                }
            }
            item {
                StatsCard(title = "Загрузка отдельных ядер") {
                    if (data.cpuCores.isEmpty()) {
                        Text("Данные ядер недоступны на этом устройстве.")
                    } else {
                        data.cpuCores.forEach { core ->
                            val value = core.percent
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text("Ядро ${core.core + 1}", modifier = Modifier.weight(1f))
                                    Text(percentText(value))
                                }
                                if (value != null) {
                                    LinearProgressIndicator(
                                        progress = (value / 100.0).toFloat().coerceIn(0f, 1f),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                StatsCard(title = "Оперативная память устройства") {
                    StatsValue("Всего RAM", formatBytes(data.totalRamBytes))
                    StatsValue("Свободно / доступно", formatBytes(data.availableRamBytes))
                    StatsValue("Занято", formatBytes((data.totalRamBytes - data.availableRamBytes).coerceAtLeast(0L)))
                    val used = if (data.totalRamBytes > 0L) {
                        (data.totalRamBytes - data.availableRamBytes).toDouble() / data.totalRamBytes
                    } else 0.0
                    LinearProgressIndicator(
                        progress = used.toFloat().coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                StatsCard(title = "Память приложения JARVIS") {
                    StatsValue("Физическая память процесса (PSS)", formatBytes(data.appPssBytes))
                    StatsValue("Использовано Java heap", formatBytes(data.javaHeapUsedBytes))
                    StatsValue("Максимум Java heap", formatBytes(data.javaHeapMaxBytes))
                    StatsValue("Потоков приложения", data.threadCount.toString())
                }
            }
            item {
                Text(
                    "CPU процесса рассчитывается по времени CPU между замерами. Загрузка ядер читается из /proc/stat; если Android закрывает доступ, значения могут быть недоступны. PSS — оценка физической памяти процесса с учётом разделяемых страниц.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun StatsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun StatsValue(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun percentText(value: Double?): String =
    value?.let { "${"%.1f".format(java.util.Locale.US, it)}%" } ?: "Нет данных"

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes Б"
    val units = listOf("КБ", "МБ", "ГБ", "ТБ")
    var value = bytes.toDouble()
    var unit = -1
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return "${"%.1f".format(java.util.Locale.US, value)} ${units[unit]}"
}
