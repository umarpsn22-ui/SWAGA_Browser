package app.swaga.browser

import android.net.Uri
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Counts only tracker-block events reported by GeckoView in this app process. */
object ProtectionStats {
    var blockedTotal by mutableIntStateOf(0)
        private set
    var lastBlockedHost by mutableStateOf("")
        private set
    private val perSite = mutableStateMapOf<String, Int>()

    fun record(blockedUri: String, pageUrl: String?, context: Context) {
        val pageHost = Uri.parse(pageUrl.orEmpty()).host?.lowercase().orEmpty()
        val blockedHost = Uri.parse(blockedUri).host?.lowercase().orEmpty()
        blockedTotal += 1
        val prefs = context.getSharedPreferences("swaga_widget_stats", Context.MODE_PRIVATE)
        val total = prefs.getInt("blocked_total", 0) + 1
        prefs.edit().putInt("blocked_total", total).apply()
        
        if (pageHost.isNotBlank()) perSite[pageHost] = (perSite[pageHost] ?: 0) + 1
        if (blockedHost.isNotBlank()) lastBlockedHost = blockedHost
    }

    fun blockedFor(url: String?): Int {
        val host = Uri.parse(url.orEmpty()).host?.lowercase().orEmpty()
        return if (host.isBlank()) 0 else perSite[host] ?: 0
    }
}