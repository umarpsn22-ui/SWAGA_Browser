package app.swaga.browser

import app.swaga.browser.wallpaper.WallpaperConfig
import app.swaga.browser.wallpaper.WallpaperStore
import android.os.SystemClock
import app.swaga.browser.engine.SwagaGeckoTab

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import app.swaga.browser.history.Bookmark
import app.swaga.browser.history.BookmarkStore
import app.swaga.browser.history.HistoryEntry
import app.swaga.browser.history.HistoryStore
import app.swaga.browser.history.RecentSite
import app.swaga.browser.history.RecentStore
import app.swaga.browser.search.SearchEngine
import app.swaga.browser.search.SearchEngines
import app.swaga.browser.search.UrlResolver
import app.swaga.browser.tabs.Tab
import app.swaga.browser.tabs.TabSnapshot
import app.swaga.browser.tabs.TabStore
import app.swaga.browser.engine.SwagaWebView
import org.json.JSONObject
import app.swaga.browser.themes.ThemeId

data class BrowserPluginSettings(
    val textMotion: Boolean = true,
    val textSpeed: Int = 1,
    val easingCurve: Int = 0,
    val blur: Boolean = true,
    val slide: Boolean = true,
    val scale: Boolean = false,
    val rotate: Boolean = false,
    val deleteFade: Boolean = true,
    val deleteScatter: Boolean = true,
    val scatterStyle: Int = 0,
    val scatterAmount: Int = 1,
    val sendBurst: Boolean = true,
    val cursorEnabled: Boolean = true,
    val cursorSpeed: Int = 1,
    val cursorBlink: Boolean = true,
    val liquidCursor: Boolean = false,
    val liquidSelection: Boolean = true,
    val cursorShape: Int = 0,
    val cursorColor: Int = 0,
    val cursorTrail: Boolean = false,
    val haptic: Boolean = false,
    val md3Enabled: Boolean = true,
    val md3DownloadIcon: Boolean = true,
    val md3Wave: Boolean = true,
    val md3Amplitude: Int = 1,
    val md3Speed: Int = 1,
    val md3Thickness: Int = 1,
    val md3Track: Boolean = true,
    val mediaControls: Boolean = true,
    val externalPlayer: Boolean = true,
    val mediaLogs: Boolean = false,
    val liveWallpapers: Boolean = true,
) {
    companion object {
        fun load(p: android.content.SharedPreferences) = BrowserPluginSettings(
            textMotion = p.getBoolean("plugin_text_motion", true), textSpeed = p.getInt("plugin_text_speed", 1),
            easingCurve = p.getInt("plugin_text_curve", 0), blur = p.getBoolean("plugin_text_blur", true),
            slide = p.getBoolean("plugin_text_slide", true), scale = p.getBoolean("plugin_text_scale", false),
            rotate = p.getBoolean("plugin_text_rotate", false), deleteFade = p.getBoolean("plugin_text_delete_fade", true),
            deleteScatter = p.getBoolean("plugin_text_delete_scatter", true), scatterStyle = p.getInt("plugin_text_scatter_style", 0),
            scatterAmount = p.getInt("plugin_text_scatter_amount", 1), sendBurst = p.getBoolean("plugin_text_send_burst", true),
            cursorEnabled = p.getBoolean("plugin_cursor_enabled", true), cursorSpeed = p.getInt("plugin_cursor_speed", 1),
            cursorBlink = p.getBoolean("plugin_cursor_blink", true), liquidCursor = p.getBoolean("plugin_liquid_cursor", false),
            liquidSelection = p.getBoolean("plugin_liquid_selection", true), cursorShape = p.getInt("plugin_cursor_shape", 0),
            cursorColor = p.getInt("plugin_cursor_color", 0), cursorTrail = p.getBoolean("plugin_cursor_trail", false),
            haptic = p.getBoolean("plugin_haptic", false), md3Enabled = p.getBoolean("plugin_md3_enabled", true),
            md3DownloadIcon = p.getBoolean("plugin_md3_download_icon", true), md3Wave = p.getBoolean("plugin_md3_wave", true),
            md3Amplitude = p.getInt("plugin_md3_amplitude", 1), md3Speed = p.getInt("plugin_md3_speed", 1),
            md3Thickness = p.getInt("plugin_md3_thickness", 1), md3Track = p.getBoolean("plugin_md3_track", true),
            mediaControls = p.getBoolean("plugin_media_controls", true), externalPlayer = p.getBoolean("plugin_external_player", true),
            mediaLogs = p.getBoolean("plugin_media_logs", false),
            liveWallpapers = p.getBoolean("plugin_live_wallpapers", true),
        )
    }
}

class BrowserViewModel(app: Application) : AndroidViewModel(app) {

    var openAiRequested by mutableStateOf(false)

    private val prefs = app.getSharedPreferences("swaga", Context.MODE_PRIVATE)
    var startWallpaperId by mutableIntStateOf(prefs.getInt("start_wallpaper_id", 0))
        private set
    /** The user's own wallpaper (photo or video) with its framing; null when a built-in wallpaper is used. */
    /** Set by the menu; the page tools sheet (QR, site info, site data, PDF) shows while true. */
    var pageToolsRequested by mutableStateOf(false)
    /** Text selected on the page for "ИИ: выделенный текст"; the AI sheet consumes it. */
    var aiSelection by mutableStateOf<String?>(null)
    var customWallpaper by mutableStateOf(loadWallpaper())
        private set
    /** Wallpaper being edited; the start page previews it live. */
    var wallpaperDraft by mutableStateOf<WallpaperConfig?>(null)
        private set
    private val tabStore = TabStore(prefs)
    private val recentStore = RecentStore(prefs)
    private val bookmarkStore = BookmarkStore(prefs)
    private val historyStore = HistoryStore(prefs)

    var themeId by mutableStateOf(ThemeId.DARK)
        private set
    var accentIndex by mutableIntStateOf(0)
        private set
    var engineId by mutableStateOf("ddg")
        private set
    var customEngine by mutableStateOf<SearchEngine?>(null)
        private set

    var trackingProtectionEnabled by mutableStateOf(true)
        private set

    var textMotionEnabled by mutableStateOf(prefs.getBoolean("plugin_text_motion", prefs.getBoolean("text_motion", true)))
        private set
    var liquidCursorEnabled by mutableStateOf(prefs.getBoolean("plugin_liquid_cursor", prefs.getBoolean("liquid_cursor", false)))
        private set
    var md3DownloadEnabled by mutableStateOf(prefs.getBoolean("plugin_md3_enabled", prefs.getBoolean("md3_download", true)))
        private set
    var md3WaveEnabled by mutableStateOf(prefs.getBoolean("plugin_md3_wave", prefs.getBoolean("md3_wave", true)))
        private set
    var md3TrackEnabled by mutableStateOf(prefs.getBoolean("plugin_md3_track", prefs.getBoolean("md3_track", true)))
        private set
    var mediaControlsEnabled by mutableStateOf(prefs.getBoolean("plugin_media_controls", prefs.getBoolean("media_controls", true)))
        private set
    var pluginSettings by mutableStateOf(BrowserPluginSettings.load(prefs))
        private set

    fun updatePluginSettings(next: BrowserPluginSettings) {
        pluginSettings = next
        textMotionEnabled = next.textMotion
        liquidCursorEnabled = next.liquidCursor
        md3DownloadEnabled = next.md3Enabled
        md3WaveEnabled = next.md3Wave
        md3TrackEnabled = next.md3Track
        mediaControlsEnabled = next.mediaControls
        prefs.edit()
            .putBoolean("plugin_text_motion", next.textMotion).putInt("plugin_text_speed", next.textSpeed)
            .putInt("plugin_text_curve", next.easingCurve).putBoolean("plugin_text_blur", next.blur)
            .putBoolean("plugin_text_slide", next.slide).putBoolean("plugin_text_scale", next.scale)
            .putBoolean("plugin_text_rotate", next.rotate).putBoolean("plugin_text_delete_fade", next.deleteFade)
            .putBoolean("plugin_text_delete_scatter", next.deleteScatter).putInt("plugin_text_scatter_style", next.scatterStyle)
            .putInt("plugin_text_scatter_amount", next.scatterAmount).putBoolean("plugin_text_send_burst", next.sendBurst)
            .putBoolean("plugin_cursor_enabled", next.cursorEnabled).putInt("plugin_cursor_speed", next.cursorSpeed)
            .putBoolean("plugin_cursor_blink", next.cursorBlink).putBoolean("plugin_liquid_cursor", next.liquidCursor)
            .putBoolean("plugin_liquid_selection", next.liquidSelection).putInt("plugin_cursor_shape", next.cursorShape)
            .putInt("plugin_cursor_color", next.cursorColor).putBoolean("plugin_cursor_trail", next.cursorTrail)
            .putBoolean("plugin_haptic", next.haptic).putBoolean("plugin_md3_enabled", next.md3Enabled)
            .putBoolean("plugin_md3_download_icon", next.md3DownloadIcon).putBoolean("plugin_md3_wave", next.md3Wave)
            .putInt("plugin_md3_amplitude", next.md3Amplitude).putInt("plugin_md3_speed", next.md3Speed)
            .putInt("plugin_md3_thickness", next.md3Thickness).putBoolean("plugin_md3_track", next.md3Track)
            .putBoolean("plugin_media_controls", next.mediaControls).putBoolean("plugin_external_player", next.externalPlayer)
            .putBoolean("plugin_media_logs", next.mediaLogs)
            .putBoolean("plugin_live_wallpapers", next.liveWallpapers).apply()
    }

    var readerTitle by mutableStateOf("")
        private set
    var readerUrl by mutableStateOf("")
        private set
    var readerText by mutableStateOf<String?>(null)
        private set
    var readerLoading by mutableStateOf(false)
        private set
    var readerTextScale by mutableIntStateOf(100)
        private set

    /** True only for the current in-memory browsing session. Never persisted. */
    var ghostModeEnabled by mutableStateOf(false)
        private set
    var ghostTransition by mutableIntStateOf(0)
        private set
    var ghostTransitionEntering by mutableStateOf(true)
        private set

    // Normal tabs remain in memory while Ghost Mode uses a separate temporary group.
    private var normalTabsBeforeGhost: List<Tab>? = null
    private var normalActiveTabIdBeforeGhost: Long = -1L

    /** Одноразовое сообщение для Snackbar. */
    var message by mutableStateOf<String?>(null)

    val tabs = mutableStateListOf<Tab>()
    var activeTabId by mutableLongStateOf(-1L)
        private set
    val closedTabs = mutableStateListOf<TabSnapshot>()
    val recent = mutableStateListOf<RecentSite>()
    val bookmarks = mutableStateListOf<Bookmark>()
    val history = mutableStateListOf<HistoryEntry>()

    private var nextId = 1L

    private companion object {
        /** Активная вкладка + самые недавние; остальные восстанавливаются из sessionState. */
        const val MAX_LIVE_SESSIONS = 4
    }

    val activeTab: Tab? get() = tabs.firstOrNull { it.id == activeTabId }
    val engines: List<SearchEngine> get() = SearchEngines.builtIn + listOfNotNull(customEngine)
    val engine: SearchEngine get() = engines.firstOrNull { it.id == engineId } ?: SearchEngines.builtIn.first { it.id == "ddg" }

    init {
        themeId = runCatching { ThemeId.valueOf(prefs.getString("theme", "") ?: "") }.getOrDefault(ThemeId.DARK)
        accentIndex = prefs.getInt("accent", 0)
        trackingProtectionEnabled = prefs.getBoolean("tracking_protection", true)
        SwagaWebView.trackingProtectionEnabled = trackingProtectionEnabled
        engineId = prefs.getString("engine", "ddg") ?: "ddg"
        val tpl = prefs.getString("custom_tpl", null)
        if (tpl != null && SearchEngines.validateTemplate(tpl) == null) {
            customEngine = SearchEngines.custom(prefs.getString("custom_name", "") ?: "", tpl)
        }
        recent.addAll(recentStore.load())
        bookmarks.addAll(bookmarkStore.load())
        history.addAll(historyStore.load())

        val (snaps, active) = tabStore.load()
        if (snaps.isEmpty()) {
            newTab()
        } else {
            snaps.forEach { s -> tabs.add(createTab(s.url, s.title).also { it.groupName = s.group }) }
            activeTabId = tabs[active.coerceIn(0, tabs.lastIndex)].id
        }
    }

    // ---- Настройки ----

    fun setTheme(t: ThemeId) { themeId = t; prefs.edit().putString("theme", t.name).apply();  }

    /** Start-page appearance only; websites and browser chrome are not modified. */
    fun setStartWallpaper(id: Int) {
        startWallpaperId = id.coerceIn(0, 9)
        customWallpaper = null
        prefs.edit().putInt("start_wallpaper_id", startWallpaperId).remove("start_wallpaper_config")
            .remove("start_wallpaper_uri").remove("start_wallpaper_video").apply()
        WallpaperStore.prune(getApplication<Application>(), keep = null)
    }

    private fun loadWallpaper(): WallpaperConfig? {
        WallpaperConfig.fromJson(prefs.getString("start_wallpaper_config", null))?.let { return it }
        // Earlier versions stored a bare URI plus a video flag: keep that wallpaper, framed the way it used to be (cover).
        val legacy = prefs.getString("start_wallpaper_uri", null) ?: return null
        val config = WallpaperConfig(source = legacy, isVideo = prefs.getBoolean("start_wallpaper_video", false))
        prefs.edit().putString("start_wallpaper_config", config.toJson()).remove("start_wallpaper_uri").remove("start_wallpaper_video").apply()
        return config
    }

    /** Reads the current text selection of the page, then opens Swaga AI with it; says so when nothing is selected. */
    fun requestAiSelection() {
        val web = activeTab?.webView
        if (web == null) {
            message = "Открой страницу и выдели на ней текст."
            return
        }
        web.evaluateJavascript("(() => ({ text: String(window.getSelection ? window.getSelection() : '') }))()") { raw ->
            val text = runCatching { org.json.JSONObject(raw ?: "{}").optString("text") }.getOrDefault("").trim()
            if (text.isBlank()) {
                message = "Сначала выдели текст на странице."
            } else {
                aiSelection = text.take(4000)
                openAiRequested = true
            }
        }
    }

    /** Opens a link from an AI answer in a new tab; plain text (a search query) is searched with the chosen engine. */
    fun openLinkOrSearch(input: String) {
        when (val r = UrlResolver.resolve(input.trim(), engine)) {
            is UrlResolver.Resolved.Open -> newTab(r.url)
            is UrlResolver.Resolved.Rejected -> message = r.reason
            UrlResolver.Resolved.Empty -> Unit
        }
    }

    fun beginWallpaperEdit(config: WallpaperConfig) {
        wallpaperDraft = config
    }

    fun updateWallpaperDraft(config: WallpaperConfig) {
        if (wallpaperDraft != null) wallpaperDraft = config
    }

    fun cancelWallpaperEdit() {
        val draft = wallpaperDraft ?: return
        wallpaperDraft = null
        // A freshly imported original that was never applied is not kept.
        if (draft.source != customWallpaper?.source) WallpaperStore.prune(getApplication<Application>(), keep = customWallpaper?.source)
    }

    fun applyWallpaper(config: WallpaperConfig) {
        customWallpaper = config
        wallpaperDraft = null
        startWallpaperId = if (config.isVideo) 100 else 99
        prefs.edit().putInt("start_wallpaper_id", startWallpaperId).putString("start_wallpaper_config", config.toJson())
            .remove("start_wallpaper_uri").remove("start_wallpaper_video").apply()
        WallpaperStore.prune(getApplication<Application>(), keep = config.source)
    }
    fun setAccent(i: Int) { accentIndex = i; prefs.edit().putInt("accent", i).apply();  }

    fun setTrackingProtection(enabled: Boolean) {
        trackingProtectionEnabled = enabled
        prefs.edit().putBoolean("tracking_protection", enabled).apply()
        SwagaWebView.trackingProtectionEnabled = enabled
        tabs.forEach { it.webView?.setTrackingProtection(enabled) }
        message = if (enabled) "Защита от известных трекеров включена." else "Защита от трекеров выключена."
    }

    fun clearBrowsingData() {
        SwagaGeckoTab.clearSiteData(getApplication())
        tabs.forEach { tab ->
            tab.webView?.apply {
                clearHistory()
                clearCache(true)
                clearFormData()
            }
            tab.savedState = null
        }
        recentStore.clear()
        historyStore.clear()
        recent.clear()
        history.clear()
        message = "История, cookies и кэш очищены."
    }

    fun prepareReader(tab: Tab? = activeTab) {
        val current = tab
        if (current == null) {
            message = "Сначала открой страницу."
            return
        }
        val target = current.webView
        if (target == null) {
            message = "Страница ещё загружается. Попробуй снова через секунду."
            return
        }
        readerTitle = current.title.ifBlank { "Режим чтения" }
        readerUrl = current.url.orEmpty()
        readerText = null
        readerLoading = true
        val script = """(function() {
            const root = document.querySelector('article') || document.querySelector('[role=main]') || document.querySelector('main') || document.body;
            const clone = root.cloneNode(true);
            clone.querySelectorAll('script,style,nav,header,footer,aside,form,button,iframe,svg,noscript').forEach(n => n.remove());
            const text = (clone.innerText || '').replace(/\n{3,}/g, '\n\n').trim().slice(0, 40000);
            return { title: document.title || '', text: text };
        })()"""
        target.evaluateJavascript(script) { result ->
            val payload = runCatching { JSONObject(result ?: "{}") }.getOrNull()
            val extracted = payload?.optString("text").orEmpty()
            readerTitle = payload?.optString("title")?.takeIf { it.isNotBlank() } ?: readerTitle
            readerText = extracted.takeIf { it.isNotBlank() }
            readerLoading = false
            if (readerText == null) message = "Не удалось извлечь текст этой страницы."
        }
    }

    fun closeReader() {
        readerText = null
        readerLoading = false
    }

    fun changeReaderTextSize(delta: Int) {
        readerTextScale = (readerTextScale + delta).coerceIn(80, 150)
    }

    fun changePageTextZoom(tab: Tab? = activeTab, delta: Int) {
        val target = tab ?: return
        target.textZoom = (target.textZoom + delta).coerceIn(70, 200)
        target.webView?.settings?.textZoom = target.textZoom
        message = "Масштаб текста: ${target.textZoom}%"
    }

    fun removeHistoryEntry(entry: HistoryEntry) {
        history.remove(entry)
        historyStore.remove(entry)
    }

    fun clearHistory() {
        history.clear()
        historyStore.clear()
        recentStore.clear()
        recent.clear()
        message = "История посещений очищена."
    }

    fun selectEngine(id: String) {
        if (engines.none { it.id == id }) return
        engineId = id
        prefs.edit().putString("engine", id).apply()
    }

    /** Returns an error, or null when the custom engine was saved. */
    fun saveCustomEngine(name: String, template: String): String? {
        SearchEngines.validateTemplate(template)?.let { return it }
        customEngine = SearchEngines.custom(name, template)
        prefs.edit().putString("custom_name", name.trim()).putString("custom_tpl", template.trim()).apply()
        selectEngine("custom")
        return null
    }


    fun isBookmarked(url: String?): Boolean = url != null && bookmarks.any { it.url == url }

    fun toggleBookmark(tab: Tab? = activeTab) {
        if (ghostModeEnabled) {
            message = "Закладки недоступны в режиме призрака."
            return
        }
        val url = tab?.url ?: return
        val existing = bookmarks.firstOrNull { it.url == url }
        if (existing != null) {
            bookmarks.remove(existing)
            message = "Закладка удалена."
        } else {
            val title = tab.title.ifBlank { android.net.Uri.parse(url).host ?: url }
            bookmarks.add(0, Bookmark(title, url))
            message = "Добавлено в закладки."
        }
        bookmarkStore.save(bookmarks.toList())
    }

    fun removeBookmark(bookmark: Bookmark) {
        bookmarks.remove(bookmark)
        bookmarkStore.save(bookmarks.toList())
    }

    fun toggleDesktopMode(tab: Tab) {
        val webView = tab.webView ?: return
        tab.desktopMode = !tab.desktopMode
        webView.setDesktopMode(tab.desktopMode)
        message = if (tab.desktopMode) "Версия для компьютера включена." else "Мобильная версия включена." 
    }

    /**
     * Switches the currently visible tab into a temporary private session.
     * The normal page is remembered in memory and restored when Ghost Mode exits.
     * Ghost Mode state and visited pages are deliberately never written to TabStore.
     */
    fun setGhostMode(enabled: Boolean) {
        if (ghostModeEnabled == enabled) return
        message = null
        if (enabled) {
            persist()
            normalTabsBeforeGhost = tabs.toList()
            normalActiveTabIdBeforeGhost = activeTabId
            // Release normal sessions before entering the private group. Their
            // URLs and titles stay in memory only and are restored on exit.
            normalTabsBeforeGhost.orEmpty().forEach { it.webView?.release() }
            tabs.clear()
            ghostModeEnabled = true
            ghostTransitionEntering = true
            val privateTab = createTab(null, "Приватная вкладка").apply { ghostSession = true }
            tabs.add(privateTab)
            activeTabId = privateTab.id
        } else {
            // Closing private Gecko sessions drops their in-memory cookies,
            // DOM storage and private cache. Explicit user-downloaded files in
            // Android Downloads are not silently deleted.
            tabs.toList().forEach { privateTab ->
                privateTab.webView?.release()
                privateTab.sessionState = null
                privateTab.onPageLoaded = null
                privateTab.resetToStart()
            }
            tabs.clear()
            ghostModeEnabled = false
            ghostTransitionEntering = false
            normalTabsBeforeGhost?.let { tabs.addAll(it) }
            normalTabsBeforeGhost = null
            activeTabId = if (tabs.any { it.id == normalActiveTabIdBeforeGhost }) {
                normalActiveTabIdBeforeGhost
            } else {
                tabs.firstOrNull()?.id ?: -1L
            }
            normalActiveTabIdBeforeGhost = -1L
            if (tabs.isEmpty()) newTab()
        }
        ghostTransition++
    }

    fun toggleGhostMode() = setGhostMode(!ghostModeEnabled)

    // ---- Вкладки ----

    private fun createTab(url: String?, title: String): Tab =
        Tab(nextId++, url, title).also { tab ->
            tab.onPageLoaded = { loaded ->
                val u = loaded.url
                // Ghost (private) tabs must never reach the persistent history or the recent-sites list.
                if (u != null && !loaded.ghostSession && !ghostModeEnabled) {
                    val nextHistory = historyStore.add(history.toList(), loaded.title, u)
                    history.clear()
                    history.addAll(nextHistory)
                    val next = recentStore.add(recent.toList(), loaded.title, u)
                    recent.clear()
                    recent.addAll(next)
                }
            }
        }

    fun newTab(url: String? = null, select: Boolean = true): Tab {
        val tab = createTab(url, if (ghostModeEnabled) "Приватная вкладка" else "")
        tab.ghostSession = ghostModeEnabled
        if (url != null) tab.navRequest = app.swaga.browser.tabs.NavRequest(url)
        tabs.add(tab)
        if (select) {
            tab.lastUsed = SystemClock.elapsedRealtime()
            activeTabId = tab.id
            if (!ghostModeEnabled) enforceSessionBudget()
        }
        return tab
    }

    fun selectTab(tab: Tab) {
        if (tabs.none { it.id == tab.id }) return
        tab.lastUsed = SystemClock.elapsedRealtime()
        activeTabId = tab.id
        if (!ghostModeEnabled) enforceSessionBudget()
    }

    /**
     * Живых GeckoSession ограничено: каждая держит процессы/память страницы. Активная вкладка и
     * несколько последних остаются живыми (переключение мгновенное, без перезагрузки); самые
     * давние освобождаются, но их [Tab.sessionState] сохраняется, и при возврате страница
     * восстанавливается из него. В режиме призрака вытеснения нет.
     */
    fun enforceSessionBudget(maxLive: Int = MAX_LIVE_SESSIONS) {
        if (ghostModeEnabled) return
        tabs.filter { it.id != activeTabId && it.webView != null }
            .sortedByDescending { it.lastUsed }
            .drop((maxLive - 1).coerceAtLeast(0))
            .forEach { it.webView?.release() }
    }

    /** При нехватке памяти оставляем живой только видимую вкладку. */
    fun trimSessions() = enforceSessionBudget(1)

    fun closeTab(tab: Tab) {
        tab.webView?.release()
        val index = tabs.indexOf(tab)
        if (index < 0) return
        if (!ghostModeEnabled && !tab.ghostSession && tab.url != null) {
            closedTabs.add(tab.snapshot())
            if (closedTabs.size > 10) closedTabs.removeAt(0)
        }
        tabs.removeAt(index)
        if (tabs.isEmpty()) {
            newTab()
        } else if (tab.id == activeTabId) {
            activeTabId = tabs[index.coerceAtMost(tabs.lastIndex)].id
        }
    }

    fun restoreClosedTab() {
        if (ghostModeEnabled || closedTabs.isEmpty()) return
        val snap = closedTabs.removeAt(closedTabs.lastIndex)
        newTab(snap.url).groupName = snap.group
    }

    fun tabGroups(): List<String> = tabs.mapNotNull { it.groupName }.distinct()

    fun setTabGroup(tab: Tab, name: String?) {
        tab.groupName = name?.trim()?.take(24)?.ifBlank { null }
        persist()
    }

    fun closeGroup(name: String) {
        tabs.filter { it.groupName == name }.toList().forEach { closeTab(it) }
    }

    fun closeToStart(tab: Tab) {
        tab.webView?.release()
        tab.resetToStart()
    }

    // ---- Навигация ----

    fun submit(raw: String) {
        val tab = activeTab ?: newTab()
        when (val r = UrlResolver.resolve(raw, engine)) {
            is UrlResolver.Resolved.Open -> tab.load(r.url)
            is UrlResolver.Resolved.Rejected -> message = r.reason
            UrlResolver.Resolved.Empty -> Unit
        }
    }

    /** External links stay in the current tab during Ghost Mode. */
    fun openExternal(url: String) {
        val r = UrlResolver.resolve(url, engine)
        if (r is UrlResolver.Resolved.Open && !r.isSearch) {
            newTab(r.url)
        }
    }

    override fun onCleared() {
        tabs.forEach { it.webView?.release() }
        super.onCleared()
    }

    fun persist() {
        if (ghostModeEnabled) return
        val persistable = tabs.filter { !it.ghostSession }
        if (persistable.isEmpty()) return
        val list = persistable.map { it.snapshot() }
        val activeIndex = persistable.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
        tabStore.save(list, activeIndex)
    }
}