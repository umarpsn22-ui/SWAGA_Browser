package app.swaga.browser.vpn

/** A real site that publishes free VPN configurations or explains how to get one. Nothing is downloaded automatically. */
data class FreeVpnResource(
    val name: String,
    val description: String,
    val url: String,
    val format: String,
    /** True when the files of this resource can be imported into Swaga VPN (WireGuard). */
    val importable: Boolean,
    val note: String? = null,
)

object FreeVpnResources {
    val all: List<FreeVpnResource> = listOf(
        FreeVpnResource(
            name = "Proton VPN",
            description = "Официальная инструкция: WireGuard-конфигурацию создают в аккаунте (Downloads → WireGuard configuration). На бесплатном тарифе доступны не все серверы и опции.",
            url = "https://protonvpn.com/support/wireguard-configurations/",
            format = "WireGuard · .conf",
            importable = true,
            note = "Нужен аккаунт Proton.",
        ),
        FreeVpnResource(
            name = "Windscribe",
            description = "Сервис с ограниченным бесплатным тарифом. Конфигурации создаются в личном кабинете (Config Generator); доступность WireGuard и локаций зависит от тарифа.",
            url = "https://windscribe.com/",
            format = "WireGuard / OpenVPN",
            importable = true,
            note = "Подходят только WireGuard-файлы.",
        ),
        FreeVpnResource(
            name = "wgcf (Cloudflare WARP)",
            description = "Неофициальный открытый проект: утилита создаёт WireGuard-профиль для Cloudflare WARP. Запускается на компьютере или в Termux.",
            url = "https://github.com/ViRb3/wgcf",
            format = "WireGuard · .conf",
            importable = true,
            note = "Не является анонимным VPN: WARP проходит через Cloudflare.",
        ),
        FreeVpnResource(
            name = "VPN Gate",
            description = "Академический проект Университета Цукубы (Япония): публичные серверы добровольцев со списком OpenVPN-конфигураций.",
            url = "https://www.vpngate.net/en/",
            format = "OpenVPN · .ovpn",
            importable = false,
            note = "Swaga VPN пока не поддерживает OpenVPN. Серверы принадлежат третьим лицам.",
        ),
        FreeVpnResource(
            name = "VPNBook",
            description = "Бесплатные OpenVPN-конфигурации с данными для входа на сайте.",
            url = "https://www.vpnbook.com/",
            format = "OpenVPN · .ovpn",
            importable = false,
            note = "Swaga VPN пока не поддерживает OpenVPN.",
        ),
    )
}
