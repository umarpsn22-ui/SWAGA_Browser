package app.swaga.browser.ai

/** A text file the user attached to a message. */
data class AiAttachment(val name: String, val text: String, val truncated: Boolean, val bytes: Int)

object AiAttachments {
    const val MAX_FILE_BYTES = 120 * 1024
    const val MAX_CHARS = 24_000

    /** Reads attachment bytes as text; returns an error message instead when the file is not usable text. */
    fun read(name: String, bytes: ByteArray): Result<AiAttachment> {
        if (bytes.isEmpty()) return Result.failure(IllegalArgumentException("Файл пустой."))
        if (bytes.size > MAX_FILE_BYTES) return Result.failure(IllegalArgumentException("Файл больше 120 КБ. Прикрепи текстовый файл поменьше."))
        // A NUL byte in the first part is the classic sign of a binary file (image, archive, document).
        if (bytes.take(4096).any { it.toInt() == 0 }) return Result.failure(IllegalArgumentException("Это не текстовый файл: поддерживаются текст, код, JSON, CSV, Markdown."))
        val text = bytes.toString(Charsets.UTF_8)
        // Invalid UTF-8 is replaced by U+FFFD; a file full of them is not text either.
        if (text.count { it == '\uFFFD' } > text.length / 20 + 3) return Result.failure(IllegalArgumentException("Не удалось прочитать файл как текст UTF-8."))
        val cut = text.length > MAX_CHARS
        return Result.success(AiAttachment(name.take(80), if (cut) text.take(MAX_CHARS) else text, cut, bytes.size))
    }

    /** The message text sent to the chat: the question followed by the file in a code fence. */
    fun compose(question: String, attachment: AiAttachment?): String {
        if (attachment == null) return question
        val fence = if (attachment.text.contains("```")) "~~~~" else "```"
        return buildString {
            append(question.trim())
            append("\n\n[Прикреплён файл: ").append(attachment.name).append(if (attachment.truncated) ", показано первые $MAX_CHARS символов" else "").append("]\n")
            append(fence).append('\n').append(attachment.text.trimEnd()).append('\n').append(fence)
        }
    }

    fun sizeLabel(bytes: Int): String = if (bytes < 1024) "$bytes Б" else "${bytes / 1024} КБ"
}
