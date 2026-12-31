package app.swaga.browser.ai

/** One result of a history search: the chat and, when the match is inside a message, a short snippet around it. */
data class AiSearchHit(val conversation: AiConversation, val snippet: String?)

/** Searches chat titles and message texts (case-insensitive, every word of the query must occur somewhere in the chat). */
object AiChatSearch {
    fun search(conversations: List<AiConversation>, query: String): List<AiSearchHit> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return conversations.sortedByDescending { it.updatedAt }.map { AiSearchHit(it, null) }
        return conversations.sortedByDescending { it.updatedAt }.mapNotNull { chat ->
            val title = chat.title.lowercase()
            val haystacks = listOf(title) + chat.messages.map { it.content.lowercase() }
            if (!words.all { word -> haystacks.any { it.contains(word) } }) return@mapNotNull null
            val inTitle = words.all { title.contains(it) }
            val message = if (inTitle) null else chat.messages.firstOrNull { m -> words.any { m.content.lowercase().contains(it) } }
            AiSearchHit(chat, message?.let { snippet(it.content, words) })
        }
    }

    internal fun snippet(text: String, words: List<String>): String {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        val lower = flat.lowercase()
        val at = words.mapNotNull { w -> lower.indexOf(w).takeIf { it >= 0 } }.minOrNull() ?: 0
        val start = (at - 24).coerceAtLeast(0)
        val end = (at + 70).coerceAtMost(flat.length)
        return (if (start > 0) "…" else "") + flat.substring(start, end) + (if (end < flat.length) "…" else "")
    }
}
