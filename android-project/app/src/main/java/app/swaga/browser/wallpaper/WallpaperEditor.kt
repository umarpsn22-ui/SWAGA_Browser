package app.swaga.browser.wallpaper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserViewModel
import app.swaga.browser.themes.LocalSwaga
import app.swaga.browser.ui.StartPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Full-screen wallpaper editor. The preview is the real start page (same size as in the browser), so the framing,
 * the dimming and the interface on top of the wallpaper are exactly what the user will get. Nothing is saved until
 * "Применить"; the original file is never changed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallpaperEditor(
    vm: BrowserViewModel,
    draft: WallpaperConfig,
    previewWidthPx: Int,
    previewHeightPx: Int,
    onApply: (WallpaperConfig) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val c = LocalSwaga.current
    val media by produceState<WallpaperMedia?>(null, draft.source) {
        value = withContext(Dispatchers.IO) { WallpaperStore.mediaInfo(context, draft.source, draft.isVideo) }
    }
    val latest by rememberUpdatedState(draft)
    BackHandler(onBack = onCancel)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.size(with(density) { previewWidthPx.toDp() }, with(density) { previewHeightPx.toDp() })) {
            StartPage(vm = vm, onEngines = {}, onSettings = {}, onAi = {}, onIncognito = {}, preview = true)
            // The gesture layer sits above the interactive start page and swallows its touches: drag moves, pinch zooms.
            Box(
                Modifier.fillMaxSize().pointerInput(media) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val m = media ?: return@detectTransformGestures
                        vm.updateWallpaperDraft(
                            applyGesture(latest, m.width.toFloat(), m.height.toFloat(), size.width.toFloat(), size.height.toFloat(), pan.x, pan.y, zoom),
                        )
                    }
                },
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f), Color.Black)))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 36.dp, bottom = 14.dp)
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (draft.isVideo) "Видеообои" else "Обои",
                    color = c.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                Text(
                    "Сбросить кадр",
                    color = c.accent, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.updateWallpaperDraft(draft.resetToOriginal()) }.padding(8.dp),
                )
            }
            Text("Двигайте кадр пальцем, масштабируйте щипком.", color = c.dim, fontSize = 12.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WallpaperFill.values().forEach { fill ->
                    val on = draft.fill == fill
                    Text(
                        fill.title,
                        color = if (on) c.onAccent else c.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (on) c.accent else c.surfaceHigh)
                            .clickable { vm.updateWallpaperDraft(draft.copy(fill = fill, panX = 0f, panY = 0f)) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                Box(Modifier.weight(1f))
                IconPill("↺") { vm.updateWallpaperDraft(draft.copy(rotation = (draft.rotation + 270) % 360, panX = 0f, panY = 0f)) }
                IconPill("↻") { vm.updateWallpaperDraft(draft.copy(rotation = (draft.rotation + 90) % 360, panX = 0f, panY = 0f)) }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Масштаб", color = c.dim, fontSize = 12.sp)
                Slider(
                    value = draft.zoom,
                    onValueChange = { vm.updateWallpaperDraft(draft.copy(zoom = it)) },
                    valueRange = WallpaperConfig.MIN_ZOOM..WallpaperConfig.MAX_ZOOM,
                    modifier = Modifier.weight(1f),
                )
                Text(String.format(Locale.US, "%d%%", Math.round(draft.zoom * 100f)), color = c.text, fontSize = 12.sp)
            }

            if (draft.isVideo) {
                val length = media?.durationMs ?: 0L
                if (length > 0L) {
                    val (start, end) = playableRange(draft, length)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Фрагмент", color = c.dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text("${clock(start)} – ${clock(end)} из ${clock(length)}", color = c.text, fontSize = 12.sp)
                    }
                    RangeSlider(
                        value = start.toFloat()..end.toFloat(),
                        onValueChange = { range ->
                            var s = range.start.toLong()
                            var e = range.endInclusive.toLong()
                            if (e - s < MIN_FRAGMENT_MS) {
                                if (s != start) s = (e - MIN_FRAGMENT_MS).coerceAtLeast(0L) else e = (s + MIN_FRAGMENT_MS).coerceAtMost(length)
                            }
                            vm.updateWallpaperDraft(draft.copy(trimStartMs = s, trimEndMs = if (e >= length) 0L else e))
                        },
                        valueRange = 0f..length.toFloat(),
                    )
                    Text(
                        "Видео не перекодируется: проигрывается выбранный фрагмент по кругу.",
                        color = c.dim, fontSize = 11.sp, lineHeight = 15.sp,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Без звука", color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(checked = draft.muted, onCheckedChange = { vm.updateWallpaperDraft(draft.copy(muted = it)) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Отмена") }
                Button(
                    onClick = { onApply(draft) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                ) { Text("Применить", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun IconPill(label: String, onClick: () -> Unit) {
    val c = LocalSwaga.current
    Text(
        label, color = c.text, fontSize = 18.sp,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(c.surfaceHigh).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

private fun clock(ms: Long): String {
    val total = ms / 1000
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
