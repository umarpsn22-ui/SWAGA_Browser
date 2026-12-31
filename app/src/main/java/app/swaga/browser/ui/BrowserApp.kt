package app.swaga.browser.ui

import androidx.compose.ui.layout.onSizeChanged
import app.swaga.browser.wallpaper.WallpaperEditor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.random.Random
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.DownloadsController
import app.swaga.browser.engine.WebViewHost
import app.swaga.browser.tabs.Tab
import app.swaga.browser.ai.motion.MotionParticleHost
import app.swaga.browser.themes.LocalSwaga

@Composable
fun BrowserApp(vm: BrowserViewModel) {
    val c = LocalSwaga.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val tab = vm.activeTab
    var showCatIntro by remember { mutableStateOf(Random.nextInt(100) < 18) }
    LaunchedEffect(showCatIntro) { if (showCatIntro) { kotlinx.coroutines.delay(1900); showCatIntro = false } }
    var showSwitcher by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showEngines by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showReader by remember { mutableStateOf(false) }
    var showVpn by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    LaunchedEffect(vm.openAiRequested) { if (vm.openAiRequested) { showAi = true; vm.openAiRequested = false } }
    var showPlugins by remember { mutableStateOf(false) }
    var showShortcut by remember { mutableStateOf(false) }
    var showPageMedia by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    var showDownloads by remember { mutableStateOf(false) }
    val downloadBanner = DownloadsController.bannerItem
    LaunchedEffect(downloadBanner?.id) {
        if (downloadBanner != null) {
            kotlinx.coroutines.delay(5000)
            if (DownloadsController.bannerItem?.id == downloadBanner.id) DownloadsController.dismissBanner()
        }
    }

    LaunchedEffect(vm.ghostModeEnabled) {
        if (vm.ghostModeEnabled) showSwitcher = false
    }

    LaunchedEffect(vm.message) {
        val m = vm.message
        if (m != null) {
            snackbar.showSnackbar(m)
            vm.message = null
        }
    }

    // The tab switcher fully covers the page: stop rendering it while hidden behind the overlay.
    LaunchedEffect(showSwitcher, tab?.id) {
        val engine = tab?.webView ?: return@LaunchedEffect
        if (showSwitcher) engine.onPause() else engine.onResume()
    }

    var contentSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    BackHandler(enabled = showSwitcher) { showSwitcher = false }
    BackHandler(enabled = !showSwitcher && tab != null && tab.url != null) {
        if (tab != null) {
            if (tab.canGoBack) tab.webView?.goBack() else vm.closeToStart(tab)
        }
    }

    CompositionLocalProvider(LocalContentColor provides c.text) {
        MotionParticleHost(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(c.bg)
                .systemBarsPadding()
                .imePadding(),
        ) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { contentSize = it }) {
                    when {
                        tab == null -> Unit
                        tab.url == null -> StartPage(
                            vm = vm,
                            onEngines = { showEngines = true },
                            onSettings = { showSettings = true },
                            onAi = { showAi = true },
                            onIncognito = { vm.toggleGhostMode() },
                        )
                        else -> key(tab.id) { BrowserPage(tab) }
                    }
                }
                BottomBar(
                    vm = vm,
                    tab = tab,
                    onTabs = { showSwitcher = true },
                    onSettings = { showSettings = true },
                    onEngines = { showEngines = true },
                    onBookmarks = { showBookmarks = true },
                    onHistory = { showHistory = true },
                    onReader = { vm.prepareReader(tab); showReader = true },
                    onVpn = { showVpn = true },
                    onAi = { showAi = true },
                    onNewTab = { vm.newTab() },
                )
            }

            AnimatedVisibility(
                visible = showSwitcher,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(240)),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.97f, animationSpec = tween(140)),
            ) {
                TabSwitcher(vm = vm, onClose = { showSwitcher = false })
            }

            if (downloadBanner != null) {
                DownloadStartedBanner(
                    fileName = downloadBanner.name,
                    onClick = { DownloadsController.dismissBanner(); showDownloads = true },
                    modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp),
            )
            if (showCatIntro) {
                CatEntryOverlay(onDismiss = { showCatIntro = false })
            }
            vm.wallpaperDraft?.let { draft ->
                WallpaperEditor(
                    vm = vm,
                    draft = draft,
                    previewWidthPx = contentSize.width,
                    previewHeightPx = contentSize.height,
                    onApply = { vm.applyWallpaper(it) },
                    onCancel = { vm.cancelWallpaperEdit() },
                )
            }
        }
        }

        if (showDownloads) {
            DownloadsSheet(vm = vm, onDismiss = { showDownloads = false })
        }
        if (showSettings) {
            SettingsSheet(
                vm = vm,
                onDismiss = { showSettings = false },
                onEngines = { showSettings = false; showEngines = true },
                onBookmarks = { showBookmarks = true },
                onHistory = { showHistory = true },
                onVpn = { showSettings = false; showVpn = true },
                onAi = { showSettings = false; showAi = true },
                onPlugins = { showSettings = false; showPlugins = true },
                onShortcut = { showSettings = false; showShortcut = true },
            )
        }
        if (showVpn) {
            app.swaga.browser.vpn.SwagaVpnSheet(
                onDismiss = { showVpn = false },
                onOpenLink = { link -> vm.newTab(link); showVpn = false },
            )
        }
        if (showPageMedia) {
            MediaCenterSheet(tab = tab, controlsEnabled = vm.pluginSettings.mediaControls, onDismiss = { showPageMedia = false })
        }
        if (showPlugins) {
            PluginSettingsSheet(vm = vm, onDismiss = { showPlugins = false })
        }
        if (showShortcut) {
            LauncherShortcutSheet(onDismiss = { showShortcut = false })
        }
        if (vm.pageToolsRequested) {
            val activeTab = tab
            if (activeTab != null) PageToolsSheet(vm = vm, tab = activeTab, onDismiss = { vm.pageToolsRequested = false })
            else vm.pageToolsRequested = false
        }
        if (showAi) {
            app.swaga.browser.ai.SwagaAiSheet(
                onDismiss = { showAi = false; vm.aiSelection = null },
                pageTitle = tab?.title,
                pageUrl = tab?.url,
                pluginSettings = vm.pluginSettings,
                selection = vm.aiSelection,
                onSelectionUsed = { vm.aiSelection = null },
                onOpenLink = { link -> vm.openLinkOrSearch(link); showAi = false; vm.aiSelection = null },
                onRequestPageContext = { callback ->
                    val active = vm.activeTab?.webView
                    if (active == null) callback(null) else active.evaluateJavascript("""(() => {
                        const root = document.querySelector('article') || document.querySelector('[role=main]') || document.querySelector('main') || document.body;
                        const clone = root.cloneNode(true);
                        clone.querySelectorAll('script,style,nav,header,footer,aside,form,button,iframe,svg,noscript').forEach(n => n.remove());
                        return {title: document.title || '', text: (clone.innerText || '').replace(/\n{3,}/g, '\n\n').trim().slice(0, 7000)};
                    })()""") { raw ->
                        val extracted = runCatching { org.json.JSONObject(raw ?: "{}").optString("text") }.getOrNull()
                        callback(extracted?.takeIf { it.isNotBlank() })
                    }
                },
            )
        }
        if (showEngines) {
            EngineSheet(vm = vm, onDismiss = { showEngines = false })
        }
        if (showHistory) {
            HistorySheet(
                vm = vm,
                onDismiss = { showHistory = false },
                onOpen = { url -> showHistory = false; vm.submit(url) },
            )
        }
        if (showReader) {
            ReaderSheet(vm = vm, onDismiss = { showReader = false; vm.closeReader() })
        }
        if (showBookmarks) {
            BookmarksSheet(
                vm = vm,
                onDismiss = { showBookmarks = false },
                onOpen = { url -> showBookmarks = false; vm.submit(url) },
            )
        }
    }
}

@Composable
private fun BrowserPage(tab: Tab) {
    val c = LocalSwaga.current
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (tab.loading) {
                LinearProgressIndicator(
                    progress = { tab.progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = c.accent,
                    trackColor = Color.Transparent,
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            WebViewHost(tab)
            val err = tab.error
            if (err != null) {
                ErrorOverlay(err) {
                    tab.error = null
                    tab.webView?.reload()
                }
            }
        }
    }
}

@Composable
private fun ErrorOverlay(message: String, onRetry: () -> Unit) {
    val c = LocalSwaga.current
    Box(Modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = c.dim, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
            Text("Страница не открылась", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(message, color = c.dim, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            ) { Text("Повторить") }
        }
    }
}


@Composable
private fun DownloadStartedBanner(
    fileName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSwaga.current
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Скачивание началось", color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(fileName, color = c.dim, fontSize = 12.sp, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = c.accent,
                trackColor = c.outline,
            )
            Text("Нажми, чтобы открыть загрузки", color = c.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}