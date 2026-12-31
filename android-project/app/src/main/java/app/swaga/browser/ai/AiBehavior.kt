package app.swaga.browser.ai

import android.content.Context

/** How the assistant answers. Stored on the device, applied to every request. */
data class AiBehavior(
    /** 0 = short, 1 = normal, 2 = detailed. */
    val style: Int = 1,
    /** 0 = same language as the question, 1 = Russian, 2 = English. */
    val language: Int = 0,
    /** 0 = precise, 1 = balanced, 2 = free. */
    val creativity: Int = 1,
) {
    fun temperature(): Double = when (creativity.coerceIn(0, 2)) {
        0 -> 0.2
        2 -> 0.8
        else -> 0.42
    }

    /** Extra rules appended to the system prompt; empty for the default behaviour. */
    fun promptRules(): String = buildList {
        when (style.coerceIn(0, 2)) {
            0 -> add("Отвечай кратко: самую суть, без вступлений и повторов, обычно до 5 предложений.")
            2 -> add("Отвечай подробно и по шагам, с примерами там, где они помогают.")
        }
        when (language.coerceIn(0, 2)) {
            1 -> add("Всегда отвечай на русском языке.")
            2 -> add("Always answer in English.")
        }
        if (creativity.coerceIn(0, 2) == 0) add("Не выдумывай факты: если не уверен, так и скажи.")
    }.joinToString("\n")

    companion object {
        private const val PREFS = "swaga_ai_behavior"

        fun load(context: Context): AiBehavior {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return AiBehavior(p.getInt("style", 1).coerceIn(0, 2), p.getInt("language", 0).coerceIn(0, 2), p.getInt("creativity", 1).coerceIn(0, 2))
        }

        fun save(context: Context, behavior: AiBehavior) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("style", behavior.style).putInt("language", behavior.language).putInt("creativity", behavior.creativity).apply()
        }
    }
}

/** A ready-made request shown as a chip. [needsPage] chips switch the page context on. */
data class AiSuggestion(val label: String, val prompt: String, val needsPage: Boolean = true)

object AiSuggestions {
    private fun host(url: String?): String = runCatching { java.net.URI(url ?: "").host.orEmpty().removePrefix("www.").lowercase() }.getOrDefault("")

    /** Suggestions that fit the open page; without a page only general questions are offered. */
    fun forPage(url: String?, title: String?): List<AiSuggestion> {
        if (url.isNullOrBlank()) return listOf(
            AiSuggestion("Как включить VPN?", "Как включить VPN в Swaga?", needsPage = false),
            AiSuggestion("Как защитить приватность?", "Как лучше защитить приватность в этом браузере?", needsPage = false),
        )
        val h = host(url)
        val specific = when {
            h.endsWith("youtube.com") || h == "youtu.be" || h.endsWith("vimeo.com") || h.endsWith("twitch.tv") -> listOf(
                AiSuggestion("О чём это видео", "По названию и описанию на странице объясни, о чём это видео. Если данных мало, так и скажи."),
                AiSuggestion("Вопросы после просмотра", "Составь 5 вопросов для проверки понимания по описанию этого видео."),
            )
            h.endsWith("github.com") || h.endsWith("gitlab.com") || h.endsWith("stackoverflow.com") || h.endsWith("developer.android.com") -> listOf(
                AiSuggestion("Объяснить код", "Объясни, что делает код или проект на этой странице, и как им пользоваться."),
                AiSuggestion("Возможные проблемы", "Найди на странице возможные проблемы или ограничения и предложи, как их обойти."),
            )
            h.endsWith("wikipedia.org") -> listOf(
                AiSuggestion("Главное из статьи", "Перескажи главное из этой статьи в 5–7 пунктах."),
                AiSuggestion("Простыми словами", "Объясни тему статьи простыми словами, как для школьника."),
            )
            h.contains("amazon.") || h.contains("ozon.") || h.contains("wildberries") || h.contains("aliexpress") || h.contains("ebay.") -> listOf(
                AiSuggestion("Плюсы и минусы", "По описанию и отзывам на странице назови плюсы и минусы товара."),
                AiSuggestion("На что обратить внимание", "На что стоит обратить внимание перед покупкой этого товара?"),
            )
            else -> emptyList()
        }
        val general = listOf(
            AiSuggestion("Кратко", "Кратко перескажи эту страницу."),
            AiSuggestion("Объяснить", "Объясни простыми словами, о чём эта страница и что на ней важно."),
            AiSuggestion("Перевести", "Переведи основное содержание страницы на русский язык."),
            AiSuggestion("Подобрать запросы", "Предложи 4 поисковых запроса, чтобы глубже изучить тему этой страницы. Оформи каждый как ссылку вида [запрос](swaga-search:слово+слово), где пробелы в адресе заменены на +."),
        )
        return (specific + general).distinctBy { it.label }.take(6)
    }

    /** Actions for a text selected on a page. */
    fun forSelection(text: String): List<AiSuggestion> {
        val quoted = quote(text)
        return listOf(
            AiSuggestion("Перевести", "Переведи на русский (если текст русский, то на английский), сохрани смысл и тон:\n$quoted", needsPage = false),
            AiSuggestion("Объяснить", "Объясни простыми словами, что означает этот фрагмент:\n$quoted", needsPage = false),
            AiSuggestion("Кратко", "Сожми этот фрагмент до 2–3 предложений:\n$quoted", needsPage = false),
            AiSuggestion("Исправить текст", "Исправь ошибки и улучши читаемость, не меняя смысл. Верни только готовый текст:\n$quoted", needsPage = false),
            AiSuggestion("Проверить факты", "Какие утверждения в этом фрагменте стоит проверить и где это можно сделать? Не выдумывай источники.\n$quoted", needsPage = false),
        )
    }

    private fun quote(text: String): String {
        val clean = text.trim().take(4000)
        return clean.lines().joinToString("\n") { "> $it" }
    }
}

/** Joins an interrupted answer with its continuation without doubling or losing whitespace. */
fun joinContinuation(previous: String, continuation: String): String {
    val next = continuation.trimStart('\n')
    if (previous.isEmpty()) return next
    if (next.isEmpty()) return previous
    val glue = if (previous.last().isWhitespace() || next.first().isWhitespace() || next.first() in ".,;:!?)]}»…") "" else " "
    return previous + glue + next
}

/** Recently used models (most recent first), for the quick model switcher. */
object AiModelHistory {
    private const val PREFS = "swaga_ai_models"

    fun recent(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("recent", "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun remember(context: Context, model: String) {
        if (model.isBlank()) return
        val next = (listOf(model) + recent(context).filterNot { it == model }).take(8)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("recent", next.joinToString("\n")).apply()
    }
}
