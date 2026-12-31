package app.swaga.browser.ui

import app.swaga.browser.ai.motion.MotionConfig
import app.swaga.browser.ai.motion.MotionTextField
import app.swaga.browser.ai.motion.rememberMotionController
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import app.swaga.browser.MainActivity
import app.swaga.browser.R
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.tabs.Tab
import app.swaga.browser.themes.LocalSwaga
import app.swaga.browser.themes.panel

@Composable
fun BottomBar(
    vm: BrowserViewModel,
    tab: Tab?,
    onTabs: () -> Unit,
    onSettings: () -> Unit,
    onEngines: () -> Unit,
    onBookmarks: () -> Unit,
    onHistory: () -> Unit,
    onReader: () -> Unit,
    onVpn: () -> Unit,
    onAi: () -> Unit,
    onNewTab: () -> Unit,
) {
    val ctx = LocalContext.current
    val c = LocalSwaga.current
    var menu by remember { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var showProtection by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    val onPage = tab != null && tab.url != null

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .panel(RoundedCornerShape(27.dp), elevated = true)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (tab != null && onPage) {
            IconButton(onClick = {
                if (tab.canGoBack) tab.webView?.goBack() else vm.closeToStart(tab)
            }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
            }
            key(tab.id) {
                AddressPill(vm = vm, tab = tab, onEngines = onEngines, modifier = Modifier.weight(1f))
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        IconButton(
            onClick = onNewTab,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Новая вкладка", tint = c.text)
        }
        IconButton(onClick = onTabs, modifier = Modifier.size(40.dp)) {
            TabsCountIcon(vm.tabs.size)
        }

        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Меню")
            }
            val menuShape = RoundedCornerShape(22.dp)
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                shape = menuShape,
                containerColor = c.surface,
                tonalElevation = 0.dp,
                shadowElevation = 3.dp,
                modifier = Modifier.panel(menuShape, elevated = true),
            ) {
                DropdownMenuItem(
                    text = { Text("Вперёд") },
                    enabled = tab?.canGoForward == true,
                    onClick = { menu = false; tab?.webView?.goForward() },
                )
                DropdownMenuItem(
                    text = { Text(if (tab?.loading == true) "Остановить загрузку" else "Обновить страницу") },
                    enabled = onPage,
                    onClick = {
                        menu = false
                        if (tab?.loading == true) tab.webView?.stopLoading() else tab?.webView?.reload()
                    },
                )
                if (!vm.ghostModeEnabled) {
                    DropdownMenuItem(
                        text = { Text(if (vm.isBookmarked(tab?.url)) "Убрать из закладок" else "Добавить в закладки") },
                        enabled = onPage,
                        onClick = { menu = false; vm.toggleBookmark(tab) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Новая вкладка") },
                    onClick = { menu = false; onNewTab() },
                )
                DropdownMenuItem(
                    text = { Text(if (vm.ghostModeEnabled) "Выключить режим призрака" else "Включить режим призрака") },
                    onClick = { menu = false; vm.toggleGhostMode() },
                )
                DropdownMenuItem(
                    text = { Text("Защита и статистика") },
                    onClick = { menu = false; showProtection = true },
                )
                DropdownMenuItem(
                    text = { Text("Swaga VPN · управление") },
                    onClick = { menu = false; onVpn() },
                )
                DropdownMenuItem(
                    text = { Text("Swaga AI · помощник") },
                    onClick = { menu = false; onAi() },
                )
                if (tab?.url != null) {
                    DropdownMenuItem(
                        text = { Text("Инструменты страницы") },
                        onClick = { menu = false; vm.pageToolsRequested = true },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Загрузки") },
                    onClick = { menu = false; showDownloads = true },
                )
                DropdownMenuItem(
                    text = { Text("Найти на странице") },
                    enabled = onPage,
                    onClick = { menu = false; findQuery = ""; showFind = true },
                )
                DropdownMenuItem(
                    text = { Text("Режим чтения") },
                    enabled = onPage,
                    onClick = { menu = false; onReader() },
                )
                DropdownMenuItem(
                    text = { Text("Увеличить текст") },
                    enabled = onPage,
                    onClick = { menu = false; vm.changePageTextZoom(tab, 10) },
                )
                DropdownMenuItem(
                    text = { Text("Уменьшить текст") },
                    enabled = onPage,
                    onClick = { menu = false; vm.changePageTextZoom(tab, -10) },
                )
                DropdownMenuItem(
                    text = { Text(if (tab?.desktopMode == true) "Мобильная версия" else "Версия для компьютера") },
                    enabled = onPage,
                    onClick = { menu = false; tab?.let(vm::toggleDesktopMode) },
                )
                DropdownMenuItem(
                    text = { Text("Перевести страницу") },
                    enabled = onPage && !tab?.url.isNullOrBlank(),
                    onClick = {
                        menu = false
                        val url = tab?.url
                        if (!url.isNullOrBlank()) vm.submit("https://translate.google.com/translate?sl=auto&tl=ru&u=${Uri.encode(url)}")
                    },
                )
                DropdownMenuItem(
                    text = { Text("Поделиться ссылкой") },
                    enabled = onPage,
                    onClick = {
                        menu = false
                        val url = tab?.url
                        if (url != null) {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, url)
                            }
                            ctx.startActivity(Intent.createChooser(send, null))
                        }
                    },
                )
                DropdownMenuItem(
                    text = { Text("Копировать адрес") },
                    enabled = onPage,
                    onClick = {
                        menu = false
                        val url = tab?.url
                        if (!url.isNullOrBlank()) {
                            val clipboard = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Адрес страницы", url))
                            vm.message = "Адрес скопирован."
                        }
                    },
                )
                DropdownMenuItem(
                    text = { Text("Ярлык на главный экран") },
                    enabled = onPage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
                    onClick = {
                        menu = false
                        val url = tab?.url
                        if (!url.isNullOrBlank()) {
                            val manager = ctx.getSystemService(ShortcutManager::class.java)
                            if (manager?.isRequestPinShortcutSupported == true) {
                                val shortcutIntent = Intent(ctx, MainActivity::class.java).apply {
                                    action = Intent.ACTION_VIEW
                                    data = Uri.parse(url)
                                }
                                val label = (tab.title.ifBlank { Uri.parse(url).host ?: "Сайт" }).take(24)
                                val info = ShortcutInfo.Builder(ctx, "swaga-${url.hashCode()}")
                                    .setShortLabel(label)
                                    .setLongLabel(label)
                                    .setIcon(Icon.createWithResource(ctx, R.mipmap.ic_launcher))
                                    .setIntent(shortcutIntent)
                                    .build()
                                manager.requestPinShortcut(info, null)
                            } else vm.message = "Этот лаунчер не поддерживает ярлыки."
                        }
                    },
                )
            }
        }
    }

    if (showProtection) ProtectionSheet(vm = vm, tab = tab, onDismiss = { showProtection = false })
    if (showDownloads) DownloadsSheet(vm = vm, onDismiss = { showDownloads = false })

    if (showFind) {        AppDialog(
            onDismissRequest = { showFind = false; tab?.webView?.clearMatches() },
            title = { Text("Найти на странице") },
            text = {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = { findQuery = it },
                    singleLine = true,
                    label = { Text("Текст для поиска") },
                )
            },
            confirmButton = {
                TextButton(onClick = { if (findQuery.isNotBlank()) { tab?.webView?.findAllAsync(findQuery) } }) { Text("Далее") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { tab?.webView?.findNext(false) }) { Text("Назад") }
                    TextButton(onClick = { showFind = false; tab?.webView?.clearMatches() }) { Text("Готово") }
                }
            },
        )
    }
}

@Composable
fun AddressPill(
    vm: BrowserViewModel,
    tab: Tab,
    onEngines: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSwaga.current
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(hostOf(tab.url))) }
    val plugin = vm.pluginSettings
    val animationDuration = listOf(180, 300, 450, 650)[plugin.textSpeed.coerceIn(0, 3)]
    val motion = rememberMotionController(if (plugin.textMotion) MotionConfig.from(plugin) else null)
    val focusTint by animateColorAsState(
        targetValue = if (focused) c.accent else c.outline,
        animationSpec = tween(if (plugin.textMotion) animationDuration else 1),
        label = "swaga-address-focus",
    )

    LaunchedEffect(tab.url, focused) {
        if (!focused) field = TextFieldValue(hostOf(tab.url))
    }

    Row(
        modifier
            .height(44.dp)
            .panel(RoundedCornerShape(22.dp))
            .border(1.dp, focusTint.copy(alpha = if (focused) 0.85f else 0.42f), RoundedCornerShape(22.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EngineBadge(vm.engine, 28.dp, Modifier.clickable { onEngines() })
        Spacer(Modifier.width(10.dp))
        MotionTextField(
            value = field,
            onValueChange = { field = it },
            controller = motion,
            textStyle = TextStyle(color = c.text, fontSize = 14.sp),
            accent = c.accent,
            maxLines = 1,
            singleLine = true,
            animate = focused,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri),
            keyboardActions = KeyboardActions(onGo = {
                vm.submit(field.text)
                focusManager.clearFocus()
            }),
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { st ->
                    if (st.isFocused) {
                        if (!focused) {
                            focused = true
                            val u = tab.url.orEmpty()
                            field = TextFieldValue(u, TextRange(0, u.length))
                        }
                    } else {
                        focused = false
                    }
                },
            placeholder = { Text("Поиск или адрес", color = c.dim, fontSize = 14.sp) },
        )
        if (!focused) {
            val https = tab.url?.startsWith("https://") == true
            Icon(
                imageVector = if (https) Icons.Filled.Lock else Icons.Filled.Warning,
                contentDescription = if (https) "Соединение по HTTPS" else "Соединение без шифрования",
                tint = if (https) c.dim else Color(0xFFE6A23C),
                modifier = Modifier.padding(end = 6.dp).size(16.dp),
            )
        }
    }
}