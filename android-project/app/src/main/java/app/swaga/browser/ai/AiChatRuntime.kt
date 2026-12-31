package app.swaga.browser.ai

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

enum class AiPhase { Idle, Waiting, Streaming }

/**
 * Live state of one conversation. It outlives the chat sheet: closing the sheet or rotating the phone never cancels
 * a running answer, and the finished answer is always stored.
 */
class AiSession(val id: String, initial: List<AiChatMessage>) {
    var messages by mutableStateOf(initial)
    /** Text of the answer that is being generated right now. */
    var partial by mutableStateOf("")
    var phase by mutableStateOf(AiPhase.Idle)
    /** Short progress note such as "Повторная попытка 2 из 3…". */
    var status by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    internal var job: Job? = null
    val busy: Boolean get() = phase != AiPhase.Idle
}

/**
 * Process-wide owner of Swaga AI conversations: generation, stopping, retrying and persistence.
 * Generation runs in an application-level scope, not in the composition of the chat sheet.
 */
object AiChatRuntime {
    private const val GENERATION_TIMEOUT_MS = 240_000L
    private const val PUBLISH_INTERVAL_MS = 40L
    private const val LEGACY_GREETING = "Привет! Я Swaga AI"
    private const val CONTINUE_PROMPT = "Продолжи свой предыдущий ответ ровно с того места, где он оборвался. Не повторяй уже написанное и не начинай заново."

    /** Replaceable only by unit tests. */
    internal var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** Replaceable only by unit tests. */
    internal var streamProvider: (AiConfig, List<AiChatMessage>, String?, String?, AiBehavior) -> Flow<AiEvent> =
        { config, history, page, memory, behavior -> SwagaAiClient.stream(config, history, page, memory, behavior) }
    private val sessions = HashMap<String, AiSession>()
    private var loaded = false
    private val saves = Channel<Pair<Context, AiChatArchive>>(Channel.CONFLATED)
    private var saveWorker: Job? = null

    var archive by mutableStateOf(AiChatArchive())
        private set
    /** Set when the user opens or creates a chat; until then the most recent chat is shown (see [defaultId]). */
    var activeChatId by mutableStateOf<String?>(null)
        private set
    private var defaultId: String? = null

    fun ensureLoaded(context: Context) {
        if (loaded) return
        archive = AiChatStore.load(context.applicationContext)
        loaded = true
    }

    /** The conversation shown in the sheet: the active one, otherwise the most recent, otherwise a new one. */
    fun current(context: Context): AiSession {
        ensureLoaded(context)
        val id = activeChatId ?: defaultId
            ?: (archive.conversations.maxByOrNull { it.updatedAt }?.id ?: newId()).also { defaultId = it }
        return session(id)
    }

    fun newChat(): AiSession {
        val active = (activeChatId ?: defaultId)?.let { sessions[it] }
        if (active != null && active.messages.isEmpty() && !active.busy) return active
        val id = newId()
        activeChatId = id
        return session(id)
    }

    fun openChat(id: String): AiSession {
        activeChatId = id
        return session(id)
    }

    fun deleteChat(context: Context, id: String) {
        sessions.remove(id)?.job?.cancel()
        archive = archive.copy(conversations = archive.conversations.filterNot { it.id == id })
        saveAsync(context)
        if ((activeChatId ?: defaultId) == id) {
            activeChatId = null
            defaultId = null
            newChat()
        }
    }

    fun updateArchive(context: Context, change: (AiChatArchive) -> AiChatArchive) {
        archive = change(archive)
        saveAsync(context)
    }

    fun send(
        context: Context,
        config: AiConfig,
        session: AiSession,
        text: String,
        userMemory: String?,
        pageContext: (suspend () -> String?)? = null,
        replyTo: String? = null,
    ) {
        val clean = text.trim()
        if (clean.isEmpty() || session.busy) return
        session.messages = session.messages + AiChatMessage("user", clean, quoteOf(replyTo))
        start(context, config, session, userMemory, pageContext)
    }

    /**
     * Replaces the user message at [index] with [newText] and generates a new answer. Everything after the edited
     * message is dropped (use [branch] first to keep the original conversation).
     */
    fun editAndResend(
        context: Context,
        config: AiConfig,
        session: AiSession,
        index: Int,
        newText: String,
        userMemory: String?,
        pageContext: (suspend () -> String?)? = null,
    ) {
        val clean = newText.trim()
        val original = session.messages.getOrNull(index)
        if (clean.isEmpty() || session.busy || original == null || original.role != "user") return
        session.messages = session.messages.take(index) + AiChatMessage("user", clean, original.replyTo)
        start(context, config, session, userMemory, pageContext)
    }

    fun deleteMessage(context: Context, session: AiSession, index: Int) {
        if (session.busy || index !in session.messages.indices) return
        session.messages = session.messages.filterIndexed { i, _ -> i != index }
        session.error = null
        persist(context.applicationContext, session)
    }

    /** Starts a new chat that contains the messages up to and including [index]; the original chat stays untouched. */
    fun branch(context: Context, session: AiSession, index: Int): AiSession? {
        if (index !in session.messages.indices) return null
        val origin = archive.conversations.firstOrNull { it.id == session.id }?.title ?: "Чат"
        val id = newId()
        val copy = AiConversation(id, "Ветка: " + origin.removePrefix("Ветка: ").take(40), System.currentTimeMillis(), session.messages.take(index + 1), origin)
        archive = archive.copy(conversations = (listOf(copy) + archive.conversations).take(100))
        saveAsync(context)
        activeChatId = id
        return session(id)
    }

    fun renameChat(context: Context, id: String, title: String) {
        val clean = title.trim().replace(Regex("\\s+"), " ").take(60)
        if (clean.isEmpty()) return
        archive = archive.copy(conversations = archive.conversations.map { if (it.id == id) it.copy(title = clean) else it })
        saveAsync(context)
    }

    /** Short single-line quote used when replying to a message. */
    fun quoteOf(text: String?): String? =
        text?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it.length > 180) it.take(180) + "…" else it }

    /** Regenerates the last answer, or retries after an error (the conversation then ends with a user message). */
    fun regenerate(
        context: Context,
        config: AiConfig,
        session: AiSession,
        userMemory: String?,
        pageContext: (suspend () -> String?)? = null,
    ) {
        if (session.busy) return
        val trimmed = if (session.messages.lastOrNull()?.role == "assistant") session.messages.dropLast(1) else session.messages
        if (trimmed.lastOrNull()?.role != "user") return
        session.messages = trimmed
        start(context, config, session, userMemory, pageContext)
    }

    /** Asks the model to carry on an interrupted answer; the new text is appended to the same message. */
    fun continueLast(
        context: Context,
        config: AiConfig,
        session: AiSession,
        userMemory: String?,
        pageContext: (suspend () -> String?)? = null,
    ) {
        val last = session.messages.lastOrNull()
        if (session.busy || last == null || last.role != "assistant" || !last.interrupted) return
        start(context, config, session, userMemory, pageContext, continuing = true)
    }

    fun stop(session: AiSession) {
        session.job?.cancel()
    }

    // -----------------------------------------------------------------------------------------------------

    private fun newId() = UUID.randomUUID().toString()

    private fun session(id: String): AiSession = sessions.getOrPut(id) {
        val stored = archive.conversations.firstOrNull { it.id == id }?.messages.orEmpty()
        // Older versions stored the welcome text as the first assistant message; it is now the empty-state screen.
        val cleaned = if (stored.firstOrNull()?.let { it.role == "assistant" && it.content.startsWith(LEGACY_GREETING) } == true) stored.drop(1) else stored
        AiSession(id, cleaned)
    }

    private fun start(
        context: Context,
        config: AiConfig,
        session: AiSession,
        userMemory: String?,
        pageContext: (suspend () -> String?)?,
        continuing: Boolean = false,
    ) {
        val app = context.applicationContext
        val behavior = AiBehavior.load(app)
        session.error = null
        session.partial = ""
        session.status = null
        session.phase = AiPhase.Waiting
        persist(app, session)
        val history = if (continuing) session.messages + AiChatMessage("user", CONTINUE_PROMPT) else session.messages
        session.job = scope.launch {
            val buffer = StringBuilder()
            var failure: String? = null
            var cancelled = false
            try {
                withTimeout(GENERATION_TIMEOUT_MS) {
                    val page = if (pageContext != null) {
                        session.status = "Читаю страницу…"
                        runCatching { pageContext() }.getOrNull()
                    } else null
                    session.status = null
                    var lastPublish = 0L
                    streamProvider(config, history, page, userMemory, behavior).collect { event ->
                        when (event) {
                            is AiEvent.Retry -> session.status = "Повторная попытка ${event.attempt} из ${event.max}…"
                            is AiEvent.Delta -> {
                                if (buffer.isEmpty()) {
                                    session.phase = AiPhase.Streaming
                                    session.status = null
                                }
                                buffer.append(event.text)
                                val now = SystemClock.uptimeMillis()
                                if (now - lastPublish >= PUBLISH_INTERVAL_MS) {
                                    session.partial = buffer.toString()
                                    lastPublish = now
                                }
                            }
                        }
                    }
                }
            } catch (timeout: TimeoutCancellationException) {
                failure = "Провайдер отвечает слишком долго. Попробуй ещё раз или выбери другую модель."
            } catch (stopped: CancellationException) {
                cancelled = true
                throw stopped
            } catch (error: Exception) {
                failure = friendlyError(error)
            } finally {
                // Whatever has been generated is kept, so a stop, a timeout or a broken connection never loses text.
                val text = buffer.toString().trim()
                val cut = cancelled || failure != null
                if (continuing) {
                    val last = session.messages.last()
                    if (text.isNotEmpty()) {
                        session.messages = session.messages.dropLast(1) + last.copy(content = joinContinuation(last.content, text), interrupted = cut)
                    }
                    if (!cancelled && failure == null && text.isEmpty()) failure = "Модель ничего не добавила к ответу."
                } else {
                    if (text.isNotEmpty()) session.messages = session.messages + AiChatMessage("assistant", text, interrupted = cut)
                    if (!cancelled && failure == null && text.isEmpty()) {
                        failure = "Модель вернула пустой ответ. Переформулируй вопрос или выбери другую модель."
                    }
                }
                session.error = failure
                session.partial = ""
                session.status = null
                session.phase = AiPhase.Idle
                persist(app, session)
            }
        }
    }

    internal fun friendlyError(error: Throwable): String = when (error) {
        is AiApiException -> error.message ?: "Не удалось получить ответ от модели."
        is IllegalArgumentException -> error.message ?: "Проверь настройки Swaga AI."
        is UnknownHostException -> "Нет соединения с интернетом или адрес провайдера не найден."
        is SocketTimeoutException -> "Провайдер замолчал: данных нет уже минуту. Попробуй ещё раз или выбери другую модель."
        is SSLException -> "Не удалось установить защищённое соединение с провайдером."
        is JSONException -> "Провайдер вернул ответ в неожиданном формате."
        is IOException -> "Ошибка сети: ${error.message ?: "соединение прервано"}"
        else -> error.message ?: "Не удалось получить ответ от модели."
    }

    private fun persist(context: Context, session: AiSession) {
        val old = archive.conversations.firstOrNull { it.id == session.id }
        if (session.messages.isEmpty()) {
            if (old != null) {
                archive = archive.copy(conversations = archive.conversations.filterNot { it.id == session.id })
                saveAsync(context)
            }
            return
        }
        val title = old?.title?.takeIf { it.isNotBlank() && it != "Новый чат" }
            ?: session.messages.firstOrNull { it.role == "user" }?.content?.replace("\n", " ")?.trim()?.take(42)
            ?: "Новый чат"
        val conversation = AiConversation(session.id, title, System.currentTimeMillis(), session.messages.takeLast(100), old?.branchOf)
        archive = archive.copy(
            conversations = (listOf(conversation) + archive.conversations.filterNot { it.id == session.id }).take(100),
        )
        saveAsync(context)
    }

    /** Writes the newest snapshot on a background thread; older pending snapshots are dropped, order is preserved. */
    private fun saveAsync(context: Context) {
        saves.trySend(context.applicationContext to archive)
        if (saveWorker?.isActive == true) return
        saveWorker = scope.launch(Dispatchers.IO) {
            for ((appContext, snapshot) in saves) {
                runCatching { AiChatStore.save(appContext, snapshot) }
            }
        }
    }
}
