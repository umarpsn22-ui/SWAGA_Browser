package app.swaga.browser.wallpaper

import org.json.JSONObject

enum class WallpaperFill(val title: String) {
    /** Fill the screen, cropping what does not fit. */
    Cover("Заполнить"),
    /** Show everything; empty areas stay black (good on OLED). */
    Fit("Вписать"),
    /** Stretch to the screen edges, ignoring the proportions. */
    Stretch("Растянуть"),
}

/**
 * Non-destructive description of the start page wallpaper. The original file is never modified: every adjustment
 * lives here, so "return to the original" simply means resetting these values.
 */
data class WallpaperConfig(
    /** URI of the stored original (a file in app storage, or a document URI for very large videos). */
    val source: String,
    val isVideo: Boolean,
    val fill: WallpaperFill = WallpaperFill.Cover,
    /** 1 = the size chosen by [fill]; larger values zoom in. */
    val zoom: Float = 1f,
    /** Position of the picture, -1..1 across the room the picture has to move (0 = centred). */
    val panX: Float = 0f,
    val panY: Float = 0f,
    /** 0, 90, 180 or 270 degrees clockwise. */
    val rotation: Int = 0,
    /** Video only: the played fragment in milliseconds; [trimEndMs] == 0 means "until the end". */
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val muted: Boolean = true,
) {
    /** The framing and the video fragment back to their defaults; the source stays. */
    fun resetToOriginal() = copy(fill = WallpaperFill.Cover, zoom = 1f, panX = 0f, panY = 0f, rotation = 0, trimStartMs = 0L, trimEndMs = 0L)

    fun toJson(): String = JSONObject()
        .put("source", source).put("video", isVideo).put("fill", fill.name)
        .put("zoom", zoom.toDouble()).put("panX", panX.toDouble()).put("panY", panY.toDouble())
        .put("rotation", rotation).put("trimStart", trimStartMs).put("trimEnd", trimEndMs).put("muted", muted)
        .toString()

    companion object {
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 5f

        fun fromJson(raw: String?): WallpaperConfig? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                WallpaperConfig(
                    source = o.getString("source"),
                    isVideo = o.optBoolean("video"),
                    fill = runCatching { WallpaperFill.valueOf(o.optString("fill", "Cover")) }.getOrDefault(WallpaperFill.Cover),
                    zoom = o.optDouble("zoom", 1.0).toFloat().coerceIn(MIN_ZOOM, MAX_ZOOM),
                    panX = o.optDouble("panX", 0.0).toFloat().coerceIn(-1f, 1f),
                    panY = o.optDouble("panY", 0.0).toFloat().coerceIn(-1f, 1f),
                    rotation = ((o.optInt("rotation", 0) % 360) + 360) % 360 / 90 * 90,
                    trimStartMs = o.optLong("trimStart", 0L).coerceAtLeast(0L),
                    trimEndMs = o.optLong("trimEnd", 0L).coerceAtLeast(0L),
                    muted = o.optBoolean("muted", true),
                )
            }.getOrNull()
        }
    }
}

/** Result of [wallpaperTransform]: values for Compose's graphicsLayer, in pixels of the target box. */
data class WallpaperTransform(
    val scaleX: Float,
    val scaleY: Float,
    val rotation: Float,
    val translationX: Float,
    val translationY: Float,
    /** How far the picture can be moved in each direction from the centre (0 when it does not overflow the box). */
    val maxPanX: Float,
    val maxPanY: Float,
)

/**
 * Places a picture of [contentW]x[contentH] pixels, centred in a [boxW]x[boxH] box. The same function drives the
 * editor preview and the start page, so what is previewed is exactly what is shown.
 */
fun wallpaperTransform(
    contentW: Float,
    contentH: Float,
    boxW: Float,
    boxH: Float,
    config: WallpaperConfig,
): WallpaperTransform {
    val quarter = config.rotation % 180 != 0
    val rw = if (quarter) contentH else contentW
    val rh = if (quarter) contentW else contentH
    val zoom = config.zoom.coerceIn(WallpaperConfig.MIN_ZOOM, WallpaperConfig.MAX_ZOOM)
    val sx: Float
    val sy: Float
    when (config.fill) {
        WallpaperFill.Cover -> { val s = maxOf(boxW / rw, boxH / rh) * zoom; sx = s; sy = s }
        WallpaperFill.Fit -> { val s = minOf(boxW / rw, boxH / rh) * zoom; sx = s; sy = s }
        WallpaperFill.Stretch -> { sx = boxW / rw * zoom; sy = boxH / rh * zoom }
    }
    val maxPanX = maxOf(0f, (rw * sx - boxW) / 2f)
    val maxPanY = maxOf(0f, (rh * sy - boxH) / 2f)
    return WallpaperTransform(
        // graphicsLayer scales the unrotated content, so for a quarter turn the axes swap.
        scaleX = if (quarter) sy else sx,
        scaleY = if (quarter) sx else sy,
        rotation = config.rotation.toFloat(),
        translationX = config.panX.coerceIn(-1f, 1f) * maxPanX,
        translationY = config.panY.coerceIn(-1f, 1f) * maxPanY,
        maxPanX = maxPanX,
        maxPanY = maxPanY,
    )
}

/** Clamps a video fragment to the real length; returns the playable (start, end) in milliseconds. */
fun playableRange(config: WallpaperConfig, durationMs: Long): Pair<Long, Long> {
    val length = durationMs.coerceAtLeast(0L)
    val start = config.trimStartMs.coerceIn(0L, maxOf(0L, length - MIN_FRAGMENT_MS))
    val rawEnd = if (config.trimEndMs <= 0L) length else config.trimEndMs.coerceAtMost(length)
    val end = maxOf(rawEnd, minOf(length, start + MIN_FRAGMENT_MS))
    return start to end
}

const val MIN_FRAGMENT_MS = 1_000L

/**
 * Applies a drag ([dragX], [dragY] in pixels, finger direction) and a pinch ([zoomChange], 1 = unchanged) to [config].
 * The picture follows the finger, stays inside the room it has, and keeps its position relative to the centre when zooming.
 */
fun applyGesture(
    config: WallpaperConfig,
    contentW: Float,
    contentH: Float,
    boxW: Float,
    boxH: Float,
    dragX: Float,
    dragY: Float,
    zoomChange: Float,
): WallpaperConfig {
    val before = wallpaperTransform(contentW, contentH, boxW, boxH, config)
    val newZoom = (config.zoom * zoomChange).coerceIn(WallpaperConfig.MIN_ZOOM, WallpaperConfig.MAX_ZOOM)
    val ratio = newZoom / config.zoom
    val after = wallpaperTransform(contentW, contentH, boxW, boxH, config.copy(zoom = newZoom))
    val tx = before.translationX * ratio + dragX
    val ty = before.translationY * ratio + dragY
    return config.copy(
        zoom = newZoom,
        panX = if (after.maxPanX > 0f) (tx / after.maxPanX).coerceIn(-1f, 1f) else 0f,
        panY = if (after.maxPanY > 0f) (ty / after.maxPanY).coerceIn(-1f, 1f) else 0f,
    )
}
