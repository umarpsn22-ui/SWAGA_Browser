package app.swaga.browser.ui
import app.swaga.browser.wallpaper.WallpaperLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.swaga.browser.ai.motion.MotionConfig
import app.swaga.browser.ai.motion.MotionTextField
import app.swaga.browser.ai.motion.rememberMotionController
import android.net.Uri
import android.graphics.BitmapFactory
import android.widget.ImageView
import android.os.Build
import android.graphics.drawable.Drawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.ImageDecoder
import android.content.Context

import app.swaga.browser.R
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.themes.LocalSwaga
import app.swaga.browser.themes.appButton
import app.swaga.browser.themes.panel

private data class QuickLink(val title: String, val url: String)

private val defaultQuickLinks = listOf(
    QuickLink("Wikipedia", "https://ru.wikipedia.org"),
    QuickLink("YouTube", "https://www.youtube.com"),
    QuickLink("GitHub", "https://github.com"),
    QuickLink("Telegram", "https://web.telegram.org"),
    QuickLink("VK", "https://vk.com"),
    QuickLink("Habr", "https://habr.com"),
    QuickLink("Reddit", "https://www.reddit.com"),
    QuickLink("Карты", "https://www.openstreetmap.org"),
)



private fun loadQuickLinks(context: Context): List<QuickLink> = runCatching {
    val raw = context.getSharedPreferences("swaga_start_links", Context.MODE_PRIVATE).getString("items", null)
        ?: return@runCatching defaultQuickLinks
    val array = org.json.JSONArray(raw)
    (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val title = item.optString("title").trim()
        val url = item.optString("url").trim()
        if (title.isBlank() || url.isBlank()) null else QuickLink(title.take(32), url)
    }
}.getOrDefault(defaultQuickLinks)

private fun saveQuickLinks(context: Context, links: List<QuickLink>) {
    val array = org.json.JSONArray()
    links.forEach { link ->
        array.put(org.json.JSONObject().put("title", link.title).put("url", link.url))
    }
    context.getSharedPreferences("swaga_start_links", Context.MODE_PRIVATE)
        .edit().putString("items", array.toString()).apply()
}


@Composable
fun StartPage(
    vm: BrowserViewModel,
    onEngines: () -> Unit,
    onSettings: () -> Unit,
    onAi: () -> Unit,
    onIncognito: () -> Unit,
    /** True in the wallpaper editor: draws the wallpaper being edited and keeps its player running. */
    preview: Boolean = false,
) {
    val c = LocalSwaga.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var links by remember { mutableStateOf(loadQuickLinks(context)) }
    var editorIndex by remember { mutableStateOf<Int?>(null) }
    var editorTitle by remember { mutableStateOf("") }
    var editorUrl by remember { mutableStateOf("") }
    var editorError by remember { mutableStateOf<String?>(null) }
    fun openLinkEditor(index: Int?) {
        editorIndex = index
        editorTitle = index?.let { links.getOrNull(it)?.title }.orEmpty()
        editorUrl = index?.let { links.getOrNull(it)?.url }.orEmpty()
        editorError = null
    }
    if (editorIndex != null || editorIndex == -1) {
        AlertDialog(
            onDismissRequest = { editorIndex = null },
            title = { Text(if (editorIndex == -1) "Добавить сайт" else "Изменить сайт") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedTextField(value = editorTitle, onValueChange = { editorTitle = it }, singleLine = true, label = { Text("Название") })
                    OutlinedTextField(value = editorUrl, onValueChange = { editorUrl = it }, singleLine = true, label = { Text("Адрес сайта") })
                    editorError?.let { Text(it, color = Color(0xFFE57373), fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val title = editorTitle.trim()
                    var url = editorUrl.trim()
                    if (title.isBlank() || url.isBlank()) {
                        editorError = "Заполни название и адрес."
                    } else {
                        if (!url.contains("://")) url = "https://$url"
                        if (!url.startsWith("https://") && !url.startsWith("http://")) {
                            editorError = "Укажи адрес сайта с http:// или https://."
                        } else {
                            val next = links.toMutableList()
                            val item = QuickLink(title.take(32), url)
                            if (editorIndex == -1) next.add(item) else next[editorIndex!!] = item
                            links = next
                            saveQuickLinks(context, next)
                            editorIndex = null
                        }
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (editorIndex != -1) TextButton(onClick = {
                        val next = links.toMutableList()
                        next.removeAt(editorIndex!!)
                        links = next
                        saveQuickLinks(context, next)
                        editorIndex = null
                    }) { Text("Удалить", color = Color(0xFFE57373)) }
                    TextButton(onClick = { editorIndex = null }) { Text("Отмена") }
                }
            },
        )
    }
    // The editor previews the draft; the start page behind the editor must not run a second video decoder.
    val wallpaper = if (preview) vm.wallpaperDraft ?: vm.customWallpaper else if (vm.wallpaperDraft == null) vm.customWallpaper else null
    val wallpaperTransition = rememberInfiniteTransition(label = "live-wallpaper")
    val wallpaperShift by wallpaperTransition.animateFloat(0f, 1f, infiniteRepeatable(tween(14500, easing = LinearEasing), RepeatMode.Reverse), label = "wallpaper-shift")
    val motion = if (vm.pluginSettings.liveWallpapers) wallpaperShift else 0.5f
    val wallpaperBrush = when (vm.startWallpaperId) {
        1 -> Brush.linearGradient(listOf(Color(0xFF08152F), Color(0xFF173B68), Color(0xFF07101E)), start = Offset(0f, 500f * motion), end = Offset(900f * (1f - motion), 1500f))
        2 -> Brush.linearGradient(listOf(Color(0xFF061A16), Color(0xFF145244), Color(0xFF06110E)), start = Offset(0f, 700f * motion), end = Offset(1000f, 1200f))
        3 -> Brush.linearGradient(listOf(Color(0xFF1A1030), Color(0xFF40306F), Color(0xFF0C0818)), start = Offset(800f * motion, 0f), end = Offset(0f, 1500f))
        4 -> Brush.linearGradient(listOf(Color(0xFF2B1512), Color(0xFF704036), Color(0xFF130D19)), start = Offset(0f, 1200f * motion), end = Offset(900f, 0f))
        5 -> Brush.linearGradient(listOf(Color(0xFF101216), Color(0xFF343A45), Color(0xFF111318)))
        6 -> Brush.linearGradient(listOf(Color(0xFF061A2D), Color(0xFF00A6A6), Color(0xFF071022)), start = Offset(1000f * motion, 0f), end = Offset(0f, 1400f))
        7 -> Brush.linearGradient(listOf(Color(0xFF061B18), Color(0xFF2B7A62), Color(0xFF10142B)), start = Offset(0f, 1400f * motion), end = Offset(1100f, 0f))
        8 -> Brush.linearGradient(listOf(Color(0xFF090B24), Color(0xFF43318C), Color(0xFF070916)), start = Offset(1100f * motion, 400f), end = Offset(0f, 1500f))
        9 -> Brush.linearGradient(listOf(Color(0xFF17191F), Color(0xFF606A7B), Color(0xFF0C0E13)), start = Offset(0f, 1000f * motion), end = Offset(1200f, 100f))
        else -> Brush.linearGradient(listOf(c.bg, c.bg))
    }

    Box(Modifier.fillMaxSize().background(wallpaperBrush)) {
        wallpaper?.let { WallpaperLayer(it, Modifier.fillMaxSize()) }
        // A subtle animated color veil keeps labels readable while allowing
        // the wallpaper to remain visibly alive rather than a static tint.
        val glowX = 180f + 1050f * motion
        val glowY = 180f + 1000f * (1f - motion)
        Box(Modifier.fillMaxSize().background(
            Brush.radialGradient(
                colors = listOf(c.accent.copy(alpha = if (vm.pluginSettings.liveWallpapers) 0.17f else 0.08f), Color.Transparent),
                center = Offset(glowX, glowY),
                radius = 920f,
            )
        ))
        if (vm.startWallpaperId != 0 || wallpaper != null) {
            Box(Modifier.fillMaxSize().background(c.bg.copy(alpha = if (wallpaper != null) 0.47f else 0.30f)))
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
    Modifier
        .fillMaxWidth()
        .padding(top = 14.dp, bottom = 8.dp)
        .padding(horizontal = 2.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        "SwagaBrowser",
        color = c.text,
        fontSize = 19.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.65).sp,
      )
    }
    Box(
      Modifier.size(40.dp).appButton(CircleShape, onClick = onSettings),
      contentAlignment = Alignment.Center,
    ) {
      Icon(Icons.Filled.Settings, contentDescription = "Настройки", tint = c.text, modifier = Modifier.size(19.dp))
    }
  }

            Spacer(Modifier.height(8.dp))
  SwagaHero()
  Spacer(Modifier.height(9.dp))

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(61.dp)
                    .panel(RoundedCornerShape(23.dp), elevated = true)
                    .padding(start = 11.dp, end = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EngineBadge(vm.engine, 35.dp, Modifier.clickable { onEngines() })
                Spacer(Modifier.width(11.dp))
                val motion = rememberMotionController(if (vm.pluginSettings.textMotion) MotionConfig.from(vm.pluginSettings) else null)
                var searchTarget by remember { mutableStateOf<FloatArray?>(null) }
                var queryField by remember { mutableStateOf(TextFieldValue(query)) }
                if (queryField.text != query) queryField = TextFieldValue(query, TextRange(query.length))
                fun submitQuery() {
                    // The emptied field flies towards the search button (if "Эффект перехода" is enabled).
                    motion.armSend(android.os.SystemClock.uptimeMillis(), searchTarget)
                    vm.submit(query)
                    query = ""
                    focusManager.clearFocus()
                }
                MotionTextField(
                    value = queryField,
                    onValueChange = { queryField = it; query = it.text },
                    controller = motion,
                    textStyle = TextStyle(color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    accent = c.accent,
                    maxLines = 1,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, keyboardType = KeyboardType.Uri),
                    keyboardActions = KeyboardActions(onSearch = { submitQuery() }),
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Поиск или адрес сайта", color = c.dim, fontSize = 14.sp) },
                )
                Box(
                    Modifier
                        .size(45.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(c.accent.copy(alpha = 0.25f), c.accent.copy(alpha = 0.10f)),
                            ),
                        )
                        .onGloballyPositioned {
                            val p = it.positionInRoot()
                            searchTarget = floatArrayOf(p.x + it.size.width / 2f, p.y + it.size.height / 2f)
                        }
                        .clickable { submitQuery() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Search, contentDescription = "Искать", tint = c.accent, modifier = Modifier.size(21.dp))
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StartAction("Режим ИИ", Modifier.weight(1f), onAi)
                StartAction("Инкогнито", Modifier.weight(1f), onIncognito)
            }

            Spacer(Modifier.height(19.dp))

            if (!vm.ghostModeEnabled && vm.closedTabs.isNotEmpty()) {
                val lastClosed = vm.closedTabs.last()
                Row(
                    Modifier.fillMaxWidth()
                        .appButton(RoundedCornerShape(16.dp)) { vm.restoreClosedTab() }
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("↶", color = c.accent, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Вернуть закрытую вкладку", color = c.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(lastClosed.title.ifBlank { lastClosed.url ?: "Последняя вкладка" }, color = c.dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("Открыть", color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
            }

            if (vm.ghostModeEnabled) {
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(c.accent.copy(alpha = 0.13f))
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(c.accent))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "ПРИВАТНЫЙ СЕАНС АКТИВЕН",
                        color = c.accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.85.sp,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { openLinkEditor(-1) }) { Text("Настроить сайты", color = c.accent, fontSize = 12.sp) }
            }
            links.chunked(4).forEachIndexed { rowIndex, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { colIndex, link ->
                        val linkIndex = rowIndex * 4 + colIndex
                        Tile(link.title, Modifier.weight(1f), onLongClick = { openLinkEditor(linkIndex) }) { vm.submit(link.url) }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (vm.bookmarks.isNotEmpty() && !vm.ghostModeEnabled) {
                Spacer(Modifier.height(23.dp))
                SectionTitle("ИЗБРАННОЕ")
                Spacer(Modifier.height(9.dp))
                vm.bookmarks.take(3).forEach { bookmark ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .appButton(RoundedCornerShape(16.dp)) { vm.submit(bookmark.url) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Letter(hostOf(bookmark.url), 34.dp)
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(bookmark.title, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(hostOf(bookmark.url), color = c.dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("↗", color = c.dim, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(7.dp))
                }
            }

            Spacer(Modifier.height(34.dp))
        }
    }
}

@Composable
private fun SwagaHero() {
    val c = LocalSwaga.current
    Row(
        Modifier.fillMaxWidth().height(76.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                "#SWAGAA",
                color = Color(0xFFF7F9FF),
                fontSize = 31.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-2.2).sp,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(
                    shadow = Shadow(c.text.copy(alpha = 0.20f), Offset(0f, 2f), 10f),
                ),
            )
        }
        Spacer(Modifier.width(8.dp))
        SwagaHeroVideo()
    }
}

@Suppress("NewApi")
@Composable
private fun SwagaHeroVideo() {
    val context = LocalContext.current
    val hero: Drawable = remember(context) {
        val animated = if (Build.VERSION.SDK_INT >= 28) runCatching {
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, R.raw.swaga_hero_alpha))
        }.getOrNull() as? AnimatedImageDrawable else null
        animated?.apply { repeatCount = AnimatedImageDrawable.REPEAT_INFINITE }
            ?: BitmapDrawable(
                context.resources,
                BitmapFactory.decodeResource(context.resources, R.raw.swaga_hero_alpha)
                    ?: throw IllegalStateException("Transparent hero image is missing")
            )
    }
    DisposableEffect(hero) {
        (hero as? AnimatedImageDrawable)?.start()
        onDispose { (hero as? AnimatedImageDrawable)?.stop() }
    }
    AndroidView(
        factory = { viewContext ->
            ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = null
                setImageDrawable(hero)
                contentDescription = "Анимированный логотип Swaga"
            }
        },
        update = { view ->
            if (view.drawable !== hero) view.setImageDrawable(hero)
            (hero as? AnimatedImageDrawable)?.let { if (!it.isRunning) it.start() }
        },
        modifier = Modifier.size(76.dp),
    )
}

@Composable
private fun StartAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Box(
        modifier
            .height(43.dp)
            .panel(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = c.text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    val c = LocalSwaga.current
    Text(text, color = c.dim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.35.sp)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Tile(title: String, modifier: Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Column(
        modifier
            .height(76.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Transparent)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Letter(title, 39.dp)
        Spacer(Modifier.height(5.dp))
        Text(
            title,
            color = c.text,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Letter(label: String, size: androidx.compose.ui.unit.Dp) {
    val c = LocalSwaga.current
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(c.surfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label.take(1).uppercase(),
            color = c.text,
            fontSize = (size.value * 0.41f).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}