package app.swaga.browser


import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.WebResponse
import java.io.InputStream
import java.util.UUID
import kotlin.concurrent.thread

class DownloadItem(
    val id: String,
    val name: String,
    val source: String,
    val total: Long,
    val mime: String,
) {
    var downloaded by mutableLongStateOf(0L)
    var speed by mutableLongStateOf(0L)
    var state by mutableStateOf("Загрузка")
    var fileUri by mutableStateOf<Uri?>(null)
    var error by mutableStateOf<String?>(null)
    @Volatile var cancelled = false
    @Volatile var paused = false
    @Volatile var stream: InputStream? = null
    val gate = java.lang.Object()
}

object DownloadsController {
    val items = mutableStateListOf<DownloadItem>()
    var bannerItem by mutableStateOf<DownloadItem?>(null)
        private set
    private val main = Handler(Looper.getMainLooper())

    fun accept(context: Context, response: WebResponse) {
        val body = response.body ?: return
        val headers = response.headers
        val disposition = headers.entries.firstOrNull { it.key.equals("content-disposition", true) }?.value.orEmpty()
        val suggested = Regex("filename\\*?=(?:UTF-8''|\\\")?([^;\\\"]+)", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)?.let { Uri.decode(it.trim().trim('"')) }
        val fromUrl = Uri.parse(response.uri).lastPathSegment
        val name = (suggested ?: fromUrl ?: "download").substringAfterLast('/').take(120).ifBlank { "download" }
        val total = headers.entries.firstOrNull { it.key.equals("content-length", true) }?.value?.toLongOrNull() ?: -1L
        val mime = headers.entries.firstOrNull { it.key.equals("content-type", true) }?.value?.substringBefore(';') ?: "application/octet-stream"
        val item = DownloadItem(UUID.randomUUID().toString(), name, response.uri, total, mime)
        main.post {
            items.add(0, item)
            bannerItem = item
            
        }
        thread(name = "SwagaDownload-${item.id}") { transfer(context.applicationContext, item, body) }
    }

    /** Adds a stream produced by the app itself (a saved page) to the downloads list and writes it to Downloads/SwagaBrowser. */
    fun saveStream(context: Context, name: String, mime: String, source: String, input: InputStream) {
        val item = DownloadItem(UUID.randomUUID().toString(), name.take(120), source, -1L, mime)
        main.post {
            items.add(0, item)
            bannerItem = item
        }
        thread(name = "SwagaSave-${item.id}") { transfer(context.applicationContext, item, input) }
    }

    private fun transfer(context: Context, item: DownloadItem, input: InputStream) {
        item.stream = input
        var uri: Uri? = null
        try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, item.name)
                put(MediaStore.Downloads.MIME_TYPE, item.mime)
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SwagaBrowser")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
            }
            uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Не удалось создать файл")
            val output = context.contentResolver.openOutputStream(uri) ?: throw IllegalStateException("Не удалось открыть файл")
            output.use { out ->
                input.use { source ->
                    val buffer = ByteArray(64 * 1024)
                    var lastBytes = 0L
                    var lastTime = System.currentTimeMillis()
                    while (true) {
                        synchronized(item.gate) {
                            while (item.paused && !item.cancelled) {
                                item.state = "Пауза"
                                item.gate.wait()
                            }
                        }
                        if (item.cancelled) throw InterruptedException("Отменено")
                        val count = source.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                        item.downloaded += count
                        val now = System.currentTimeMillis()
                        if (now - lastTime >= 700) {
                            item.speed = ((item.downloaded - lastBytes) * 1000L / (now - lastTime)).coerceAtLeast(0L)
                            lastBytes = item.downloaded
                            lastTime = now
                        }
                        item.state = "Загрузка"
                    }
                }
            }
            if (item.cancelled) throw InterruptedException("Отменено")
            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                context.contentResolver.update(uri, done, null, null)
            }
            item.fileUri = uri
            item.state = "Готово"
            item.speed = 0L
            main.post {  }
        } catch (_: InterruptedException) {
            uri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            item.state = "Отменено"
            item.speed = 0L
        } catch (t: Throwable) {
            uri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            item.error = t.message ?: "Ошибка загрузки"
            item.state = "Ошибка"
            item.speed = 0L
        } finally {
            item.stream = null
            runCatching { input.close() }
        }
    }

    fun dismissBanner() { bannerItem = null }

    fun pause(item: DownloadItem) { item.paused = true; item.state = "Пауза" }
    fun resume(item: DownloadItem) { synchronized(item.gate) { item.paused = false; item.gate.notifyAll() }; item.state = "Загрузка" }
    fun cancel(item: DownloadItem) { item.cancelled = true; synchronized(item.gate) { item.paused = false; item.gate.notifyAll() }; runCatching { item.stream?.close() } }
    fun remove(item: DownloadItem) { if (item.state == "Загрузка" || item.state == "Пауза") cancel(item); items.remove(item) }
    fun open(context: Context, item: DownloadItem) {
        val uri = item.fileUri ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}