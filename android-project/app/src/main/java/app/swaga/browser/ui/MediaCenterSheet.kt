package app.swaga.browser.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.media.BrowserMediaController
import app.swaga.browser.media.BrowserMediaInfo
import app.swaga.browser.tabs.Tab
import app.swaga.browser.themes.LocalSwaga

@Composable
fun MediaCenterSheet(tab: Tab?, controlsEnabled: Boolean = true, onDismiss: () -> Unit) {
    val c = LocalSwaga.current
    var info by remember { mutableStateOf(BrowserMediaInfo()) }
    var seekValue by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(tab?.id) {
        while (true) {
            BrowserMediaController.refresh(tab) { latest ->
                info = latest
                if (latest.available) {
                    seekValue = latest.currentTime
                    speed = latest.speed
                }
            }
            kotlinx.coroutines.delay(1300)
        }
    }
    AppSheet(onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Медиаплеер Swaga", color = c.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            if (!controlsEnabled) {
                Text("Управление медиа текущей страницы отключено. Включи его во вкладке «Настройки плагинов».", color = c.dim, fontSize = 13.sp, lineHeight = 19.sp)
            } else if (!info.available) {
                Text("На текущей странице пока нет аудио или видео. Запусти воспроизведение на сайте, и здесь появятся управление и информация о дорожке.", color = c.dim, fontSize = 13.sp, lineHeight = 19.sp)
                TextButton(onClick = { BrowserMediaController.refresh(tab) { info = it } }) { Text("Проверить ещё раз", color = c.accent) }
            } else {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surfaceHigh).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("♫", color = c.accent, fontSize = 34.sp)
                    Text(info.title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    Text(listOf(info.artist, info.site).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Текущая вкладка" }, color = c.dim, fontSize = 11.sp)
                }
                if (info.duration > 0f) {
                    Slider(
                        value = seekValue.coerceIn(0f, info.duration),
                        onValueChange = { seekValue = it },
                        onValueChangeFinished = { BrowserMediaController.action(tab, "seek", seekValue) },
                        valueRange = 0f..info.duration.coerceAtLeast(1f),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMediaTime(seekValue), color = c.dim, fontSize = 10.sp)
                        Text(formatMediaTime(info.duration), color = c.dim, fontSize = 10.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { BrowserMediaController.action(tab, "back10") }) { Text("−10 сек", color = c.text) }
                    Button(onClick = { BrowserMediaController.action(tab, "toggle"); info = info.copy(playing = !info.playing) }, colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                        Text(if (info.playing) "Пауза" else "Продолжить")
                    }
                    TextButton(onClick = { BrowserMediaController.action(tab, "forward30") }) { Text("+30 сек", color = c.text) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (info.muted) "Звук выключен" else "Звук включён", color = c.text, modifier = Modifier.weight(1f), fontSize = 12.sp)
                    TextButton(onClick = { BrowserMediaController.action(tab, "mute"); info = info.copy(muted = !info.muted) }) { Text(if (info.muted) "Включить" else "Без звука", color = c.accent) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Скорость", color = c.dim, fontSize = 12.sp)
                    listOf(.75f, 1f, 1.25f, 1.5f, 2f).forEach { rate ->
                        TextButton(onClick = { speed = rate; BrowserMediaController.action(tab, "speed", rate) }) {
                            Text("${rate}x", color = if (speed == rate) c.accent else c.dim, fontSize = 11.sp)
                        }
                    }
                }
            }
            Text("Плеер управляет только аудио и видео на текущей странице SwagaBrowser.", color = c.dim, fontSize = 10.sp, lineHeight = 15.sp)
        }
    }
}

private fun formatMediaTime(seconds: Float): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}