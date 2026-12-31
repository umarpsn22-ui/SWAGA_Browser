package app.swaga.browser.media

import app.swaga.browser.tabs.Tab
import org.json.JSONObject

 data class BrowserMediaInfo(
    val available: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val site: String = "",
    val playing: Boolean = false,
    val muted: Boolean = false,
    val currentTime: Float = 0f,
    val duration: Float = 0f,
    val speed: Float = 1f,
    val sourceUrl: String = "",
)

object BrowserMediaController {
    private const val QUERY = """(() => {
      const media = [...document.querySelectorAll('audio,video')];
      const isDirectFile = u => /\.(mp3|m4a|aac|wav|flac|ogg|opus|mp4|webm|mkv|mov)(?:[?#]|$)/i.test(u || '');
      const direct = [...document.querySelectorAll('a[href]')].map(a => a.href).find(isDirectFile)
        || performance.getEntriesByType('resource').map(e => e.name).find(isDirectFile) || '';
      const og = document.querySelector('meta[property=' + JSON.stringify('og:audio:secure_url') + '],meta[property=' + JSON.stringify('og:audio') + '],meta[property=' + JSON.stringify('og:video:secure_url') + '],meta[property=' + JSON.stringify('og:video') + ']')?.content || '';
      if (!media.length && !direct && !og) return null;
      if (!media.length) {
        const source = direct || og;
        const pathName = source.split('?')[0].split('/').pop() || 'Медиафайл';
        let title = pathName;
        try { title = decodeURIComponent(pathName); } catch (_) {}
        return { title, artist: '', site: location.hostname || '', playing: false, muted: false, currentTime: 0, duration: 0, speed: 1, sourceUrl: source };
      }
      const el = media.find(x => !x.paused && !x.ended) || media.find(x => x.currentTime > 0) || media[0];
      const meta = navigator.mediaSession && navigator.mediaSession.metadata;
      const childSource = el.querySelector('source[src]')?.src || '';
      return {
        title: (meta && meta.title) || el.getAttribute('title') || document.title || 'Медиа со страницы',
        artist: (meta && meta.artist) || '',
        site: location.hostname || '',
        playing: !el.paused && !el.ended,
        muted: !!el.muted,
        currentTime: Number(el.currentTime || 0),
        duration: Number.isFinite(el.duration) ? Number(el.duration) : 0,
        speed: Number(el.playbackRate || 1),
        sourceUrl: el.currentSrc || el.src || childSource || direct || og || ''
      };
    })()"""

    fun refresh(tab: Tab?, callback: (BrowserMediaInfo) -> Unit) {
        val web = tab?.webView
        if (web == null) {
            callback(BrowserMediaInfo())
            return
        }
        web.evaluateJavascript(QUERY) { raw ->
            val parsed = runCatching { JSONObject(raw ?: "null") }.getOrNull()
            if (parsed == null || raw == "null") {
                callback(BrowserMediaInfo())
            } else {
                callback(BrowserMediaInfo(
                    available = true,
                    title = parsed.optString("title", "Медиа со страницы").take(120),
                    artist = parsed.optString("artist").take(80),
                    site = parsed.optString("site").take(80),
                    playing = parsed.optBoolean("playing"),
                    muted = parsed.optBoolean("muted"),
                    currentTime = parsed.optDouble("currentTime", 0.0).toFloat().coerceAtLeast(0f),
                    duration = parsed.optDouble("duration", 0.0).toFloat().coerceAtLeast(0f),
                    speed = parsed.optDouble("speed", 1.0).toFloat().coerceIn(.25f, 4f),
                    sourceUrl = parsed.optString("sourceUrl").take(2048),
                ))
            }
        }
    }

    fun action(tab: Tab?, action: String, value: Float = 0f) {
        val el = "const all=[...document.querySelectorAll('audio,video')];const e=all.find(x=>!x.paused&&!x.ended)||all.find(x=>x.currentTime>0)||all[0];if(!e)return false;"
        val body = when (action) {
            "toggle" -> "if(e.paused){e.play().catch(()=>{});}else{e.pause();}"
            "back10" -> "e.currentTime=Math.max(0,(e.currentTime||0)-10);"
            "forward30" -> "e.currentTime=Math.min(Number.isFinite(e.duration)?e.duration:1e12,(e.currentTime||0)+30);"
            "mute" -> "e.muted=!e.muted;"
            "speed" -> "e.playbackRate=${value.coerceIn(.5f, 2f)};"
            "seek" -> "e.currentTime=${value.coerceAtLeast(0f)};"
            else -> return
        }
        tab?.webView?.evaluateJavascript("(() => {$el$body return true;})()") { }
    }
}