package app.swaga.browser.vpn

sealed interface VpnState {
    data object Disconnected : VpnState
    data class Preparing(val profileId: String) : VpnState
    data class Connected(val profileId: String, val protocol: String) : VpnState
    data class Error(val message: String) : VpnState
}

data class VpnMetrics(
    val downloadBytesPerSecond: Long = 0,
    val uploadBytesPerSecond: Long = 0,
    val receivedBytes: Long = 0,
    val sentBytes: Long = 0,
    val uptimeMillis: Long = 0,
    val lastHandshakeEpochMillis: Long = 0,
    /** The last 60 one-second samples, for the speed charts. */
    val downloadHistory: List<Long> = emptyList(),
    val uploadHistory: List<Long> = emptyList(),
) 