package app.swaga.browser.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL

/** Server address of a WireGuard configuration. */
data class VpnEndpoint(val host: String, val port: Int?)

object VpnEndpoints {
    private val line = Regex("""(?im)^\s*Endpoint\s*=\s*(\S+)\s*(?:#.*)?$""")

    /** First `Endpoint = host:port` of the file; understands `[v6]:port`, bare IPv6 and host names. */
    fun parse(raw: String): VpnEndpoint? {
        val value = line.find(raw)?.groupValues?.get(1)?.trim() ?: return null
        if (value.startsWith("[")) {
            val close = value.indexOf(']')
            if (close < 2) return null
            val host = value.substring(1, close)
            val port = value.substring(close + 1).removePrefix(":").toIntOrNull()
            return VpnEndpoint(host, port)
        }
        if (value.count { it == ':' } > 1) return VpnEndpoint(value, null) // bare IPv6 without a port
        val host = value.substringBeforeLast(':', value)
        val port = if (value.contains(':')) value.substringAfterLast(':').toIntOrNull() else null
        return host.takeIf { it.isNotBlank() }?.let { VpnEndpoint(it, port) }
    }

    /** Only globally routable addresses can be located: private, loopback, link-local and unique-local ones cannot. */
    fun isPublic(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) return false
        if (address is Inet4Address) {
            val b = address.address
            val first = b[0].toInt() and 255
            val second = b[1].toInt() and 255
            if (first == 100 && second in 64..127) return false // carrier-grade NAT
            if (first == 169 && second == 254) return false
            if (first == 0 || first >= 240) return false
        }
        if (address is Inet6Address) {
            if ((address.address[0].toInt() and 0xFE) == 0xFC) return false // fc00::/7 unique local
        }
        return true
    }
}

/** A public IP-geolocation service: how to build the request for an IP and how to read the country code. */
class GeoService(val name: String, val url: (String) -> String, val parse: (String) -> String?)

sealed interface GeoResult {
    data class Found(val countryCode: String, val ip: String, val service: String) : GeoResult
    /** [reason] is shown to the user as the explanation for "Неизвестная страна". */
    data class Unknown(val reason: String) : GeoResult
}

/**
 * Finds the country of a VPN server from its address. Only the server's public IP address leaves the device, to a
 * public geolocation service; keys, passwords and the content of the configuration are never sent anywhere.
 */
object VpnGeo {
    private fun field(json: String, vararg names: String): String? = runCatching {
        val o = JSONObject(json)
        names.firstNotNullOfOrNull { n -> if (o.isNull(n)) null else o.optString(n).takeIf { it.isNotBlank() } }
    }.getOrNull()

    val ipwho = GeoService("ipwho.is", { ip -> "https://ipwho.is/$ip?fields=success,country_code" }) { body ->
        if (runCatching { JSONObject(body).optBoolean("success", true) }.getOrDefault(false)) VpnCountries.normalise(field(body, "country_code")) else null
    }

    val geojs = GeoService("geojs.io", { ip -> "https://get.geojs.io/v1/ip/country/$ip.json" }) { body ->
        VpnCountries.normalise(field(body, "country", "country_code"))
    }

    val defaultServices: List<GeoService> = listOf(ipwho, geojs)

    suspend fun locate(
        host: String,
        services: List<GeoService> = defaultServices,
        resolver: (String) -> List<InetAddress> = { name -> InetAddress.getAllByName(name).toList() },
        fetch: (String) -> String? = ::httpGet,
    ): GeoResult = withContext(Dispatchers.IO) {
        val addresses = runCatching { resolver(host) }.getOrNull()
            ?: return@withContext GeoResult.Unknown("Адрес сервера не удалось разрешить через DNS.")
        val address = addresses.firstOrNull { VpnEndpoints.isPublic(it) }
            ?: return@withContext GeoResult.Unknown("Сервер находится во внутренней сети: страну определить нельзя.")
        val ip = address.hostAddress.orEmpty().substringBefore('%')
        for (service in services) {
            val body = runCatching { fetch(service.url(ip)) }.getOrNull() ?: continue
            val code = service.parse(body) ?: continue
            return@withContext GeoResult.Found(code, ip, service.name)
        }
        GeoResult.Unknown("Сервисы геолокации не вернули страну для этого адреса.")
    }

    private fun httpGet(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 6_000
            c.readTimeout = 6_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("User-Agent", "SwagaBrowser")
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText().take(8_000) } else null
        } finally {
            c.disconnect()
        }
    }
}
