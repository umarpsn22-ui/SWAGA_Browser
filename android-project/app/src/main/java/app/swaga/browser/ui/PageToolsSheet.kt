package app.swaga.browser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.DownloadsController
import app.swaga.browser.engine.SwagaGeckoTab
import app.swaga.browser.tabs.Tab
import app.swaga.browser.themes.LocalSwaga

private enum class Panel { None, Info, Qr, Data }

/**
 * Tools for the open page: connection info, QR code, site data, PDF and "ask AI about the selection". Every action
 * works on the real page of the active tab.
 */
@Composable
fun PageToolsSheet(vm: BrowserViewModel, tab: Tab, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = LocalSwaga.current
    var panel by remember { mutableStateOf(Panel.None) }
    var status by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val url = tab.url
    val host = siteHost(url)
    val shareable = url != null && (url.startsWith("http://") || url.startsWith("https://"))

    AppSheet(onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Инструменты страницы", color = c.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                tab.title.ifBlank { host ?: "Стартовая страница" },
                color = c.dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 10.dp),
            )

            ToolRow("Информация о сайте", siteVerdict(url, tab.security).headline, panel == Panel.Info) {
                panel = if (panel == Panel.Info) Panel.None else Panel.Info
            }
            if (panel == Panel.Info) {
                val verdict = siteVerdict(url, tab.security)
                Column(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).background(levelColor(verdict.level, c.dim), CircleShape))
                        Text(verdict.headline, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                    verdict.details.forEach { Text(it, color = c.dim, fontSize = 13.sp, lineHeight = 18.sp) }
                }
            }

            if (shareable) {
                ToolRow("QR-код страницы", "Передать ссылку на другое устройство", panel == Panel.Qr) {
                    panel = if (panel == Panel.Qr) Panel.None else Panel.Qr
                }
                if (panel == Panel.Qr) QrPanel(url!!, onCopy = {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Ссылка", url))
                    status = "Ссылка скопирована."
                })
            }

            if (host != null && shareable) {
                ToolRow("Данные сайта", "Cookies, локальное хранилище и кэш $host", panel == Panel.Data) {
                    panel = if (panel == Panel.Data) Panel.None else Panel.Data
                }
                if (panel == Panel.Data) {
                    Column(Modifier.padding(start = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Сайт забудет вход в аккаунт, корзину и настройки. Другие сайты и история не затрагиваются. В режиме Ghost данные сайта и так не сохраняются.",
                            color = c.dim, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        Text(
                            "Очистить данные $host",
                            color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirmClear = true }.padding(vertical = 4.dp),
                        )
                    }
                }
                ToolRow("Сохранить как PDF", "Файл появится в Загрузках", false) {
                    val web = tab.webView
                    if (web == null) {
                        status = "Страница ещё не загружена."
                    } else {
                        status = "Создаю PDF…"
                        web.saveAsPdf { stream ->
                            if (stream == null) {
                                status = "Не удалось создать PDF для этой страницы."
                            } else {
                                val name = (tab.title.ifBlank { host }).replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(80).ifBlank { "page" } + ".pdf"
                                DownloadsController.saveStream(context, name, "application/pdf", url!!, stream)
                                status = "Сохраняю «$name» в Загрузки."
                            }
                        }
                    }
                }
            }

            ToolRow("ИИ: выделенный текст", "Перевести, объяснить или сократить выделенное", false) {
                onDismiss()
                vm.requestAiSelection()
            }

            status?.let { Text(it, color = c.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        }
    }

    if (confirmClear && host != null) {
        AppDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Очистить данные сайта?") },
            text = { Text("Будут удалены cookies, локальное хранилище и кэш для $host. Страница перезагрузится.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    SwagaGeckoTab.clearSiteDataFor(context, host) { ok ->
                        status = if (ok) "Данные $host очищены." else "Не удалось очистить данные сайта."
                        if (ok) tab.webView?.reload()
                    }
                }) { Text("Очистить", color = Color(0xFFE5766E)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена", color = c.dim) } },
        )
    }
}

private fun levelColor(level: SiteLevel, neutral: Color): Color = when (level) {
    SiteLevel.Secure -> Color(0xFF22C55E)
    SiteLevel.Warning -> Color(0xFFE5B35C)
    SiteLevel.Insecure -> Color(0xFFE5766E)
    else -> neutral
}

@Composable
private fun ToolRow(title: String, subtitle: String, expanded: Boolean, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = c.dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(if (expanded) "–" else "›", color = c.dim, fontSize = 18.sp)
    }
}

@Composable
private fun QrPanel(url: String, onCopy: () -> Unit) {
    val c = LocalSwaga.current
    val matrix = remember(url) { QrEncoder.encode(url) }
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (matrix == null) {
            Text("Адрес слишком длинный для QR-кода.", color = c.dim, fontSize = 13.sp)
        } else {
            // Dark modules on a white square with a 4-module quiet zone: the combination every scanner expects.
            Canvas(Modifier.size(240.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)) {
                val quiet = 4
                val cell = size.width / (matrix.size + quiet * 2)
                for (y in 0 until matrix.size) for (x in 0 until matrix.size) {
                    if (matrix[x, y]) drawRect(Color.Black, Offset((x + quiet) * cell, (y + quiet) * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
            Text(url, color = c.dim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "Копировать ссылку",
                color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onCopy).padding(8.dp),
            )
        }
    }
}
