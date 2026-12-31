package app.swaga.browser.wallpaper

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class WallpaperMedia(val width: Int, val height: Int, val durationMs: Long)

/** Keeps the originals of custom wallpapers in app storage and decodes them for display. Originals are never edited. */
object WallpaperStore {
    private const val DIR = "wallpaper"
    private const val MAX_IMAGE_BYTES = 80L * 1024 * 1024
    private const val MAX_VIDEO_COPY_BYTES = 250L * 1024 * 1024
    private const val MAX_SIDE = 2048

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    /**
     * Copies the picked image or video into app storage (so a deleted gallery item cannot break the wallpaper) and returns
     * a default configuration for it. Videos above 250 MB are referenced in place with a persistable permission instead.
     */
    suspend fun import(context: Context, uri: Uri): WallpaperConfig = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val type = resolver.getType(uri).orEmpty()
        val isVideo = type.startsWith("video/")
        require(isVideo || type.startsWith("image/")) { "Выбери фото или видео." }
        val size = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L
        if (!isVideo) require(size <= MAX_IMAGE_BYTES) { "Фото больше 80 МБ." }
        if (isVideo && size > MAX_VIDEO_COPY_BYTES) {
            runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            return@withContext WallpaperConfig(source = uri.toString(), isVideo = true)
        }
        val extension = when {
            type.endsWith("png") -> "png"
            type.endsWith("webp") -> "webp"
            type.endsWith("mp4") -> "mp4"
            isVideo -> "vid"
            else -> "jpg"
        }
        val file = File(dir(context), "original-${System.currentTimeMillis()}.$extension")
        val written = resolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Не удалось прочитать файл.")
        if (written <= 0L) {
            file.delete()
            error("Файл пустой.")
        }
        val media = mediaInfo(context, Uri.fromFile(file).toString(), isVideo)
        if (media == null) {
            file.delete()
            error(if (isVideo) "Не удалось открыть видео." else "Не удалось открыть изображение.")
        }
        WallpaperConfig(source = Uri.fromFile(file).toString(), isVideo = isVideo)
    }

    /** Removes stored originals except [keep] (the source of the wallpaper in use, if any). */
    fun prune(context: Context, keep: String?) {
        val keepPath = keep?.let { runCatching { Uri.parse(it).path }.getOrNull() }
        dir(context).listFiles()?.forEach { if (it.absolutePath != keepPath) it.delete() }
    }

    /** Pixel size (and length for videos) as it is displayed, i.e. after EXIF / video rotation. */
    fun mediaInfo(context: Context, source: String, isVideo: Boolean): WallpaperMedia? = runCatching {
        val uri = Uri.parse(source)
        if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                var w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
                var h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (rotation % 180 != 0) { val t = w; w = h; h = t }
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
                if (w > 0 && h > 0) WallpaperMedia(w, h, duration) else null
            } finally {
                retriever.release()
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val orientation = exifOrientation(context, uri)
            val swap = orientation == ExifInterface.ORIENTATION_ROTATE_90 || orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                orientation == ExifInterface.ORIENTATION_TRANSPOSE || orientation == ExifInterface.ORIENTATION_TRANSVERSE
            if (swap) WallpaperMedia(bounds.outHeight, bounds.outWidth, 0L) else WallpaperMedia(bounds.outWidth, bounds.outHeight, 0L)
        }
    }.getOrNull()

    /** Decodes an image to at most 2048 px on its long side and applies its EXIF orientation. */
    fun decodeImage(context: Context, source: String): Bitmap? = runCatching {
        val uri = Uri.parse(source)
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return@runCatching null
        val matrix = orientationMatrix(exifOrientation(context, uri))
        if (matrix == null) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also { if (it !== raw) raw.recycle() }
    }.getOrNull()

    private fun exifOrientation(context: Context, uri: Uri): Int = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    private fun orientationMatrix(orientation: Int): Matrix? {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.setRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
            else -> return null
        }
        return m
    }
}
