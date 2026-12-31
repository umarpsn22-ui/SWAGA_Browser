package app.swaga.browser.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import app.swaga.browser.DownloadItem
import app.swaga.browser.DownloadsController
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.themes.LocalSwaga

@Composable
fun DownloadsSheet(vm: BrowserViewModel, onDismiss: () -> Unit) {
    val c = LocalSwaga.current
    val context = LocalContext.current
    AppSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Загрузки", fontSize = 21.sp, modifier = Modifier.weight(1f))
                Text("${DownloadsController.items.size}", color = c.dim, fontSize = 13.sp)
            }
            if (DownloadsController.items.isEmpty()) {
                Text("Здесь появятся файлы, которые ты скачиваешь в браузере.", color = c.dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 28.dp))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(DownloadsController.items, key = { it.id }) { item -> DownloadRow(item, context, vm) }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, context: Context, vm: BrowserViewModel) {
    val c = LocalSwaga.current
    val downloaded = item.downloaded
    val total = item.total
    val progress = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (vm.md3DownloadEnabled && vm.pluginSettings.md3DownloadIcon && (item.state == "Загрузка" || item.state == "Пауза")) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Md3DownloadIndicator(
                        progress = progress,
                        indeterminate = total <= 0,
                        wave = vm.pluginSettings.md3Wave,
                        showTrack = vm.pluginSettings.md3Track,
                        color = c.accent,
                        trackColor = c.outline,
                        modifier = Modifier.fillMaxSize(),
                        amplitude = listOf(.6f, 1f, 1.5f)[vm.pluginSettings.md3Amplitude.coerceIn(0, 2)],
                        speedMs = listOf(2200, 1450, 850)[vm.pluginSettings.md3Speed.coerceIn(0, 2)],
                        thickness = listOf(2.5f, 3f, 4f)[vm.pluginSettings.md3Thickness.coerceIn(0, 2)],
                    )
                    Text(if (total > 0) "${(progress * 100).toInt()}%" else "↓", color = c.text, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.name, fontSize = 14.sp, maxLines = 1)
                Text(item.state + (item.error?.let { ": $it" } ?: ""), color = c.dim, fontSize = 11.sp)
            }
            when (item.state) {
                "Загрузка" -> androidx.compose.material3.TextButton(onClick = { DownloadsController.pause(item) }) { Text("Пауза") }
                "Пауза" -> androidx.compose.material3.TextButton(onClick = { DownloadsController.resume(item) }) { Text("Продолжить") }
                "Готово" -> androidx.compose.material3.TextButton(onClick = { DownloadsController.open(context, item) }) { Text("Открыть") }
                "Ошибка" -> androidx.compose.material3.TextButton(onClick = { DownloadsController.remove(item) }) { Text("Убрать") }
            }
            androidx.compose.material3.TextButton(onClick = { DownloadsController.remove(item) }) { Text("Удалить") }
            if (item.state == "Загрузка" || item.state == "Пауза") androidx.compose.material3.TextButton(onClick = { DownloadsController.cancel(item) }) { Text("Отмена") }
        }
        if ((item.state == "Загрузка" || item.state == "Пауза") && !(vm.md3DownloadEnabled && vm.pluginSettings.md3DownloadIcon)) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = c.accent, trackColor = c.outline)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (total > 0) "${formatBytes(downloaded)} / ${formatBytes(total)}" else "${formatBytes(downloaded)} / размер неизвестен", color = c.dim, fontSize = 11.sp)
            Text(if (item.state == "Загрузка") "${formatBytes(item.speed)}/с" else item.state, color = c.dim, fontSize = 11.sp)
        }
        if (total > 0 && item.state == "Загрузка" && item.speed > 0) {
            val remaining = ((total - downloaded).coerceAtLeast(0) / item.speed).toInt()
            Text("Осталось примерно ${remaining / 60} мин ${remaining % 60} сек", color = c.dim, fontSize = 10.sp)
        }
    }
}

private fun formatBytes(value: Long): String {
    if (value < 1024) return "$value Б"
    val kb = value / 1024.0
    if (kb < 1024) return "%.1f КБ".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f МБ".format(mb)
    return "%.2f ГБ".format(mb / 1024.0)
}