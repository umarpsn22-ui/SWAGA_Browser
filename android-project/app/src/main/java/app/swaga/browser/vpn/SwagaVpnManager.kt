package app.swaga.browser.vpn

import android.content.Context
import android.os.SystemClock
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.UUID

object SwagaVpnManager {
    private val mutableState = MutableStateFlow<VpnState>(VpnState.Disconnected)
    val state: StateFlow<VpnState> = mutableState.asStateFlow()

    private val mutableMetrics = MutableStateFlow(VpnMetrics())
    val metrics: StateFlow<VpnMetrics> = mutableMetrics.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableDetecting = MutableStateFlow<Set<String>>(emptySet())
    /** Profiles whose country is being detected right now. */
    val detecting: StateFlow<Set<String>> = mutableDetecting.asStateFlow()
    private val mutableGeoReasons = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Why the country of a profile is unknown (shown next to "Неизвестная страна"). */
    val geoReasons: StateFlow<Map<String, String>> = mutableGeoReasons.asStateFlow()

    @Volatile private var backend: GoBackend? = null
    @Volatile private var activeProfileId = ""
    @Volatile private var connectedAtElapsed = 0L
    @Volatile private var previousSampleAt = 0L
    @Volatile private var previousRx = 0L
    @Volatile private var previousTx = 0L

    private val tunnel = object : Tunnel {
        override fun getName() = "swaga"
        override fun onStateChange(newState: Tunnel.State) {
            if (newState == Tunnel.State.DOWN) {
                mutableState.value = VpnState.Disconnected
                resetMetrics()
            } else {
                if (connectedAtElapsed == 0L) connectedAtElapsed = SystemClock.elapsedRealtime()
                mutableState.value = VpnState.Connected(activeProfileId, "WireGuard")
            }
        }
    }

    fun profiles(context: Context): List<VpnProfile> {
        migrateLegacy(context)
        return VpnProfiles.list(context)
    }

    fun selectedProfileId(context: Context): String? {
        migrateLegacy(context)
        return VpnProfiles.selectedId(context)
    }

    fun select(context: Context, id: String) = VpnProfiles.select(context, id)

    fun rename(context: Context, id: String, name: String) {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(48)
        if (clean.isNotEmpty()) VpnProfiles.update(context, id) { it.copy(name = clean) }
    }

    /** Manual choice; null means "no country". The user's choice is never overwritten by automatic detection. */
    fun setCountry(context: Context, id: String, countryCode: String?) {
        val code = VpnCountries.normalise(countryCode)
        VpnProfiles.update(context, id) {
            it.copy(
                countryCode = code,
                countrySource = if (code != null) CountrySource.Manual else CountrySource.None,
                geoCheckedAt = if (code != null) it.geoCheckedAt else System.currentTimeMillis(),
            )
        }
    }

    /**
     * Detects the country of the server from the Endpoint of the saved configuration. Only the public IP address of the
     * server is sent to a geolocation service. A manual choice is replaced only by this explicit call.
     */
    fun detectCountry(context: Context, id: String) {
        val app = context.applicationContext
        if (id in mutableDetecting.value) return
        mutableDetecting.value = mutableDetecting.value + id
        scope.launch {
            try {
                val host = VpnProfiles.list(app).firstOrNull { it.id == id }?.endpoint
                    ?: VpnConfigStore.load(app, id)?.let { VpnEndpoints.parse(it)?.host }
                val result = if (host == null) GeoResult.Unknown("В конфигурации нет адреса сервера (Endpoint).") else VpnGeo.locate(host)
                val now = System.currentTimeMillis()
                VpnProfiles.update(app, id) { p ->
                    when (result) {
                        is GeoResult.Found -> p.copy(countryCode = result.countryCode, countrySource = CountrySource.Auto, geoCheckedAt = now, endpoint = host)
                        is GeoResult.Unknown -> p.copy(countryCode = null, countrySource = CountrySource.None, geoCheckedAt = now, endpoint = host ?: p.endpoint)
                    }
                }
                mutableGeoReasons.value = if (result is GeoResult.Unknown) mutableGeoReasons.value + (id to result.reason) else mutableGeoReasons.value - id
            } finally {
                mutableDetecting.value = mutableDetecting.value - id
            }
        }
    }

    /** Detects the country of every profile that has never been checked (called when the VPN screen opens). */
    fun detectMissing(context: Context) {
        VpnProfiles.list(context)
            .filter { it.countrySource == CountrySource.None && it.geoCheckedAt == 0L && it.endpoint != null }
            .forEach { detectCountry(context, it.id) }
    }

    private fun migrateLegacy(context: Context) {
        if (VpnProfiles.list(context).isNotEmpty()) return
        val raw = VpnConfigStore.takeLegacy(context) ?: return
        val id = UUID.randomUUID().toString()
        VpnConfigStore.save(context, id, raw)
        val meta = VpnConfigMetaParser.parse(raw, null)
        VpnProfiles.add(context, VpnProfile(id, meta.name ?: "WireGuard", null, meta.location, System.currentTimeMillis(), endpoint = VpnEndpoints.parse(raw)?.host))
    }

    /** Throws a user-readable IllegalArgumentException when [raw] cannot be used as a full-tunnel WireGuard profile. */
    private fun validate(context: Context, raw: String) {
        require(raw.length in 1..256_000) { "Файл конфигурации пустой или слишком большой." }
        require(raw.contains("[Interface]", ignoreCase = true)) { "Это не файл WireGuard: нет раздела [Interface]. OpenVPN-файлы не поддерживаются." }
        val scoped = applyBrowserRouting(raw, context.packageName)
        val parsed = Config.parse(ByteArrayInputStream(scoped.toByteArray(Charsets.UTF_8)))
        require(parsed.peers.isNotEmpty()) { "В конфигурации не найден VPN-сервер." }
        val routes = Regex("(?im)^\\s*AllowedIPs\\s*=\\s*([^\\r\\n]+)")
            .findAll(scoped).flatMap { it.groupValues[1].split(',').asSequence() }
            .map { it.trim() }.toSet()
        require("0.0.0.0/0" in routes && "::/0" in routes) {
            "Нужен full-tunnel профиль с маршрутами 0.0.0.0/0 и ::/0, чтобы IPv4 и IPv6 не обходили туннель."
        }
    }

    /** Validates and stores a WireGuard file as a new profile and selects it; the country is detected in the background. */
    suspend fun importConfig(context: Context, raw: String, fileName: String?): VpnProfile = withContext(Dispatchers.IO) {
        validate(context, raw)
        val meta = VpnConfigMetaParser.parse(raw, fileName?.substringBeforeLast('.'))
        val id = UUID.randomUUID().toString()
        VpnConfigStore.save(context, id, raw)
        val profile = VpnProfile(id, meta.name ?: "WireGuard", null, meta.location, System.currentTimeMillis(), endpoint = VpnEndpoints.parse(raw)?.host)
        VpnProfiles.add(context, profile)
        detectCountry(context, id)
        profile
    }

    /** Replaces the file of a saved profile (the name stays). The country is detected again for the new server. */
    suspend fun replaceConfig(context: Context, id: String, raw: String) = withContext(Dispatchers.IO) {
        validate(context, raw)
        val current = mutableState.value
        if ((current is VpnState.Connected && current.profileId == id) || (current is VpnState.Preparing && current.profileId == id)) {
            runCatching { backend?.setState(tunnel, Tunnel.State.DOWN, null) }
            mutableState.value = VpnState.Disconnected
            resetMetrics()
        }
        VpnConfigStore.save(context, id, raw)
        val meta = VpnConfigMetaParser.parse(raw, null)
        VpnProfiles.update(context, id) {
            it.copy(
                location = meta.location,
                endpoint = VpnEndpoints.parse(raw)?.host,
                countryCode = null,
                countrySource = CountrySource.None,
                geoCheckedAt = 0L,
            )
        }
        detectCountry(context, id)
    }

    /** A message for the user instead of the raw exception text of the WireGuard backend. */
    fun describeError(t: Throwable): String {
        val reason = (t as? BackendException)?.reason?.name
        return when {
            reason == "VPN_NOT_AUTHORIZED" -> "Android не разрешил VPN. Подтверди запрос системы при подключении."
            reason == "DNS_RESOLUTION_FAILURE" -> "Не удалось найти адрес сервера (DNS). Проверь интернет и поле Endpoint в конфигурации."
            reason == "TUN_CREATION_ERROR" || reason == "UNABLE_TO_START_VPN" ->
                "Не удалось создать туннель. Возможно, уже работает другое VPN-приложение: отключи его и попробуй снова."
            reason == "TUNNEL_MISSING_CONFIG" -> "Конфигурация повреждена. Добавь файл заново."
            reason != null -> "WireGuard не смог запустить туннель ($reason)."
            t is java.net.UnknownHostException -> "Нет доступа к интернету или адрес сервера не найден."
            t is IllegalStateException || t is IllegalArgumentException -> t.message?.take(220) ?: "Не удалось подключить VPN."
            else -> t.message?.take(220) ?: "Не удалось подключить VPN."
        }
    }

    private fun applyBrowserRouting(raw: String, packageName: String): String {
        val out = StringBuilder()
        var inInterface = false
        var scopeWritten = false
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("[")) {
                inInterface = trimmed.equals("[Interface]", ignoreCase = true)
                out.append(line).append('\n')
                if (inInterface) {
                    out.append("IncludedApplications = ").append(packageName).append('\n')
                    scopeWritten = true
                }
            } else if (!(inInterface && Regex("(?i)^\\s*(IncludedApplications|ExcludedApplications)\\s*=").containsMatchIn(line))) {
                out.append(line).append('\n')
            }
        }
        require(scopeWritten) { "В конфигурации не найден раздел [Interface]." }
        return out.toString()
    }

    /** Connects [profileId]; when another profile is already connected the tunnel is switched. */
    suspend fun connect(context: Context, profileId: String) = withContext(Dispatchers.IO) {
        mutableState.value = VpnState.Preparing(profileId)
        try {
            if (backend != null && activeProfileId.isNotEmpty() && activeProfileId != profileId) {
                runCatching { backend?.setState(tunnel, Tunnel.State.DOWN, null) }
            }
            val raw = VpnConfigStore.load(context, profileId) ?: error("Конфигурация не найдена. Добавь её заново.")
            val scoped = applyBrowserRouting(raw, context.packageName)
            val config = Config.parse(ByteArrayInputStream(scoped.toByteArray(Charsets.UTF_8)))
            check(config.getInterface().getIncludedApplications().contains(context.packageName)) {
                "Не удалось ограничить VPN только браузером."
            }
            check(config.getInterface().getExcludedApplications().isEmpty()) {
                "Не удалось очистить список исключённых приложений VPN."
            }
            activeProfileId = profileId
            val engine = backend ?: GoBackend(context.applicationContext).also { backend = it }
            check(engine.setState(tunnel, Tunnel.State.UP, config) == Tunnel.State.UP) {
                "WireGuard не подтвердил запуск туннеля."
            }
            connectedAtElapsed = SystemClock.elapsedRealtime()
            previousSampleAt = 0L
            mutableMetrics.value = VpnMetrics()
            mutableState.value = VpnState.Connected(activeProfileId, "WireGuard")
        } catch (t: Throwable) {
            mutableState.value = VpnState.Error(describeError(t))
            throw t
        }
    }

    suspend fun refreshMetrics() = withContext(Dispatchers.IO) {
        val engine = backend ?: return@withContext
        if (engine.getState(tunnel) != Tunnel.State.UP) return@withContext
        val stats = engine.getStatistics(tunnel)
        val now = SystemClock.elapsedRealtime()
        val rx = stats.totalRx()
        val tx = stats.totalTx()
        val elapsed = (now - previousSampleAt).coerceAtLeast(1L)
        val downloadRate = if (previousSampleAt == 0L) 0L else ((rx - previousRx).coerceAtLeast(0L) * 1000L / elapsed)
        val uploadRate = if (previousSampleAt == 0L) 0L else ((tx - previousTx).coerceAtLeast(0L) * 1000L / elapsed)
        val handshake = stats.peers().mapNotNull { stats.peer(it)?.latestHandshakeEpochMillis() }
            .filter { it > 0L }.maxOrNull() ?: 0L
        previousSampleAt = now
        previousRx = rx
        previousTx = tx
        mutableMetrics.value = VpnMetrics(
            downloadBytesPerSecond = downloadRate,
            uploadBytesPerSecond = uploadRate,
            receivedBytes = rx,
            sentBytes = tx,
            uptimeMillis = if (connectedAtElapsed > 0L) now - connectedAtElapsed else 0L,
            lastHandshakeEpochMillis = handshake,
            downloadHistory = (mutableMetrics.value.downloadHistory + downloadRate).takeLast(60),
            uploadHistory = (mutableMetrics.value.uploadHistory + uploadRate).takeLast(60),
        )
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        try {
            backend?.setState(tunnel, Tunnel.State.DOWN, null)
        } finally {
            mutableState.value = VpnState.Disconnected
            resetMetrics()
        }
    }

    suspend fun removeProfile(context: Context, id: String) = withContext(Dispatchers.IO) {
        val current = mutableState.value
        val active = (current is VpnState.Connected && current.profileId == id) || (current is VpnState.Preparing && current.profileId == id)
        if (active) {
            runCatching { backend?.setState(tunnel, Tunnel.State.DOWN, null) }
            mutableState.value = VpnState.Disconnected
            resetMetrics()
        }
        VpnConfigStore.delete(context, id)
        VpnProfiles.remove(context, id)
    }

    private fun resetMetrics() {
        connectedAtElapsed = 0L
        previousSampleAt = 0L
        previousRx = 0L
        previousTx = 0L
        mutableMetrics.value = VpnMetrics()
    }
}