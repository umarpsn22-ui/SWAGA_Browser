package app.swaga.browser.vpn

import java.util.Locale

/** ISO countries for flags, names and the manual picker. A country is never derived from names or words. */
object VpnCountries {
    data class Country(val code: String, val name: String)

    private val ru = Locale("ru")
    private val codes: Set<String> = Locale.getISOCountries().toSet()

    /** All countries, sorted by their Russian name, for the manual picker. */
    val all: List<Country> by lazy {
        codes.map { Country(it, nameOf(it) ?: it) }.sortedBy { it.name }
    }

    fun isValid(code: String?): Boolean = code != null && code.uppercase() in codes

    fun normalise(code: String?): String? = code?.trim()?.uppercase()?.takeIf { it in codes }

    /** Russian country name for an ISO code, null for an unknown code. */
    fun nameOf(code: String?): String? {
        val c = normalise(code) ?: return null
        return Locale("", c).getDisplayCountry(ru).takeIf { it.isNotBlank() && it != c }
    }

    /** Flag emoji made of the two regional-indicator symbols; a globe when the country is unknown. */
    fun flag(code: String?): String {
        val c = normalise(code) ?: return "\uD83C\uDF10"
        return buildString { c.forEach { appendCodePoint(0x1F1E6 + (it - 'A')) } }
    }
}

/** Display values read from comments of a WireGuard file. They never decide the country. */
data class VpnConfigMeta(val name: String?, val location: String?)

object VpnConfigMetaParser {
    private val comment = Regex("""(?im)^\s*#\s*(name|location|server|city|region)\s*[:=]\s*(.+?)\s*$""")

    fun parse(raw: String, fileName: String?): VpnConfigMeta {
        val values = HashMap<String, String>()
        comment.findAll(raw).forEach { values.putIfAbsent(it.groupValues[1].lowercase(), it.groupValues[2].trim().take(80)) }
        val location = (values["location"] ?: values["server"] ?: values["city"])
            ?.let { loc -> values["region"]?.takeIf { it != loc }?.let { "$loc, $it" } ?: loc }
            ?.take(48)
        val name = (values["name"] ?: fileName)?.replace(Regex("[_]+"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.take(48)
        return VpnConfigMeta(name, location)
    }
}
