package app.swaga.browser.vpn

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A saved VPN configuration. The WireGuard file itself is stored encrypted; this is only what the UI needs. */
data class VpnProfile(
    val id: String,
    val name: String,
    val countryCode: String?,
    val location: String?,
    val createdAt: Long,
    /** Server address from the configuration (host only); the base of the country detection. */
    val endpoint: String? = null,
    /** Where [countryCode] came from. */
    val countrySource: CountrySource = CountrySource.None,
    /** When the last automatic detection ran (0 = never), so a failed lookup is not repeated on every start. */
    val geoCheckedAt: Long = 0L,
)

enum class CountrySource { None, Auto, Manual }

/** Index of saved profiles (names, countries, selection). Secrets never live here. */
internal object VpnProfiles {
    private const val PREFS = "swaga_vpn_profiles"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(context: Context): List<VpnProfile> {
        val raw = prefs(context).getString("items", null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        VpnProfile(
                            id = o.getString("id"),
                            name = o.optString("name", "WireGuard"),
                            countryCode = if (o.isNull("country")) null else o.optString("country").ifBlank { null },
                            location = if (o.isNull("location")) null else o.optString("location").ifBlank { null },
                            createdAt = o.optLong("createdAt"),
                            endpoint = if (o.isNull("endpoint")) null else o.optString("endpoint").ifBlank { null },
                            countrySource = when (o.optString("source")) {
                                "auto" -> CountrySource.Auto
                                "manual" -> CountrySource.Manual
                                else -> CountrySource.None
                            },
                            geoCheckedAt = o.optLong("geoCheckedAt"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun selectedId(context: Context): String? {
        val id = prefs(context).getString("selected", null)
        return id?.takeIf { wanted -> list(context).any { it.id == wanted } } ?: list(context).firstOrNull()?.id
    }

    fun select(context: Context, id: String) {
        if (list(context).any { it.id == id }) prefs(context).edit().putString("selected", id).apply()
    }

    private fun write(context: Context, items: List<VpnProfile>) {
        val array = JSONArray()
        items.forEach { p ->
            array.put(
                JSONObject().put("id", p.id).put("name", p.name).put("createdAt", p.createdAt)
                    .put("source", p.countrySource.name.lowercase()).put("geoCheckedAt", p.geoCheckedAt)
                    .apply {
                        p.countryCode?.let { put("country", it) }
                        p.location?.let { put("location", it) }
                        p.endpoint?.let { put("endpoint", it) }
                    },
            )
        }
        prefs(context).edit().putString("items", array.toString()).apply()
    }

    fun add(context: Context, profile: VpnProfile) {
        write(context, list(context) + profile)
        select(context, profile.id)
    }

    fun update(context: Context, id: String, change: (VpnProfile) -> VpnProfile) {
        write(context, list(context).map { if (it.id == id) change(it) else it })
    }

    fun remove(context: Context, id: String) {
        write(context, list(context).filterNot { it.id == id })
        if (prefs(context).getString("selected", null) == id) prefs(context).edit().remove("selected").apply()
    }
}
