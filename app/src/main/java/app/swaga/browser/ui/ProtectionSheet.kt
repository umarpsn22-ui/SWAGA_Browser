package app.swaga.browser.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.ProtectionStats
import app.swaga.browser.tabs.Tab
import app.swaga.browser.themes.LocalSwaga
import kotlinx.coroutines.delay

@Composable
fun ProtectionSheet(vm: BrowserViewModel, tab: Tab?, onDismiss: () -> Unit) {
    val c = LocalSwaga.current
    var elapsed by remember(tab?.id, tab?.url) { mutableLongStateOf(0L) }
    LaunchedEffect(tab?.id, tab?.url, tab?.pageStartedAtElapsed) {
        val start = tab?.pageStartedAtElapsed ?: SystemClock.elapsedRealtime()
        while (true) {
            elapsed = ((SystemClock.elapsedRealtime() - start) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    val h = elapsed / 3600
    val m = (elapsed % 3600) / 60
    val sec = elapsed % 60
    val clock = "%02d:%02d:%02d".format(h, m, sec)

    AppSheet(onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("SwagaGuard", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Защита от трекеров", fontWeight = FontWeight.Medium)
                    Text(if (vm.trackingProtectionEnabled) "Включена в GeckoView" else "Выключена",
                        color = if (vm.trackingProtectionEnabled) c.accentStrong else c.dim, fontSize = 12.sp)
                }
                Switch(
                    checked = vm.trackingProtectionEnabled,
                    onCheckedChange = vm::setTrackingProtection,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = c.success,
                        checkedBorderColor = c.success,
                        uncheckedThumbColor = c.dim,
                        uncheckedTrackColor = c.surfaceHigh,
                        uncheckedBorderColor = c.outline,
                    ),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Metric("Заблокировано", ProtectionStats.blockedTotal.toString(), Modifier.weight(1f))
                Metric("На этом сайте", ProtectionStats.blockedFor(tab?.url).toString(), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Metric("Время на сайте", clock, Modifier.weight(1f))
                Metric("Статус", if (vm.trackingProtectionEnabled) "Активна" else "Отключена", Modifier.weight(1f))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Последний заблокированный домен", color = c.dim, fontSize = 12.sp)
                Text(ProtectionStats.lastBlockedHost.ifBlank { "Пока нет событий" }, fontSize = 14.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Как работает счётчик", fontWeight = FontWeight.Medium)
                Text("Счётчик получает реальные события блокировки известных трекеров от GeckoView и обновляется во время загрузки страниц.",
                    color = c.dim, fontSize = 12.sp)
                Text("Активны списки рекламы, аналитики и соцсетей, защита от fingerprinting и криптомайнеров, изоляция сторонних cookies, удаление устаревших tracking cookies и Safe Browsing.",
                    color = c.dim, fontSize = 12.sp)
                Text("Это не полный AdGuard/EasyList и не косметический фильтр: отдельные баннеры могут оставаться. Счётчик показывает только события, которые GeckoView реально сообщил.",
                    color = c.dim, fontSize = 12.sp)
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = c.surface, contentColor = c.text)) {
                Text("Готово")
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    val c = LocalSwaga.current
    Column(modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = c.dim, fontSize = 11.sp)
        Text(value, color = c.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}