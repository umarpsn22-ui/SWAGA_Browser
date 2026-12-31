package app.swaga.browser.ui

/** Connection security of the open page, as reported by the engine (a plain copy, so it can be shown and tested). */
data class PageSecurity(
    val isSecure: Boolean,
    val isException: Boolean,
    val issuer: String?,
    val subject: String?,
    val mixedActive: Boolean,
    val mixedPassive: Boolean,
)

enum class SiteLevel { Internal, Checking, Secure, Warning, Insecure }

data class SiteVerdict(val level: SiteLevel, val headline: String, val details: List<String>)

/** What the user should know about the connection of [url]. Never claims more than the engine reported. */
fun siteVerdict(url: String?, security: PageSecurity?): SiteVerdict {
    val value = url.orEmpty()
    val scheme = value.substringBefore(':', "").lowercase()
    if (value.isBlank()) return SiteVerdict(SiteLevel.Internal, "Стартовая страница Swaga", listOf("Это внутренняя страница браузера, интернет-соединения нет."))
    if (scheme != "http" && scheme != "https") {
        return SiteVerdict(SiteLevel.Internal, "Внутренняя страница", listOf("Адрес «$scheme:» не использует защищённое интернет-соединение."))
    }
    if (scheme == "http") {
        return SiteVerdict(
            SiteLevel.Insecure,
            "Соединение не защищено",
            listOf(
                "Данные идут без шифрования: их могут увидеть или изменить владельцы сети.",
                "Не вводите пароли и данные карт на этой странице.",
            ),
        )
    }
    if (security == null) return SiteVerdict(SiteLevel.Checking, "Проверка соединения…", emptyList())
    val certificate = buildList {
        security.issuer?.takeIf { it.isNotBlank() }?.let { add("Сертификат выдан: $it") }
        security.subject?.takeIf { it.isNotBlank() }?.let { add("Владелец сертификата: $it") }
    }
    return when {
        security.isException -> SiteVerdict(
            SiteLevel.Warning,
            "Сертификат принят как исключение",
            listOf("Вы вручную разрешили открыть сайт с проблемным сертификатом. Подлинность сайта не подтверждена.") + certificate,
        )
        !security.isSecure -> SiteVerdict(
            SiteLevel.Insecure,
            "Не удалось подтвердить защиту",
            listOf("Браузер не смог проверить сертификат этого сайта.") + certificate,
        )
        security.mixedActive -> SiteVerdict(
            SiteLevel.Warning,
            "Часть страницы небезопасна",
            listOf("Страница загружает скрипты или ресурсы по незащищённому соединению: злоумышленник может изменить их.") + certificate,
        )
        security.mixedPassive -> SiteVerdict(
            SiteLevel.Warning,
            "Соединение защищено, но есть незащищённые изображения",
            listOf("Картинки или медиа загружаются без шифрования.") + certificate,
        )
        else -> SiteVerdict(
            SiteLevel.Secure,
            "Соединение защищено",
            listOf("Данные между вами и сайтом зашифрованы (HTTPS), сертификат подтверждён.") + certificate +
                "Шифрование не означает, что сам сайт честный: проверяйте адрес.",
        )
    }
}

/** Host of [url] without "www.", or null for pages without a host. */
fun siteHost(url: String?): String? =
    runCatching { java.net.URI(url ?: "").host }.getOrNull()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
