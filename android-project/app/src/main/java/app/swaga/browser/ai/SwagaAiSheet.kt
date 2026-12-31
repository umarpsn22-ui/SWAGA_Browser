package app.swaga.browser.ai

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swaga.browser.BrowserPluginSettings
import app.swaga.browser.ai.motion.MotionConfig
import app.swaga.browser.themes.LocalSwaga
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Swaga AI sheet: header, chat / history / settings panels. Generation, streaming and persistence live in
 * [AiChatRuntime], so closing the sheet never loses an answer. Answers stream in as they are generated; the input
 * field uses the ported "Text Animation" engine configured by [pluginSettings].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwagaAiSheet(
    onDismiss: () -> Unit,
    pageTitle: String? = null,
    pageUrl: String? = null,
    pluginSettings: BrowserPluginSettings = BrowserPluginSettings(),
    onRequestPageContext: (((String?) -> Unit) -> Unit)? = null,
    /** Text selected on the page when the sheet was opened from "ИИ: выделенный текст". */
    selection: String? = null,
    onSelectionUsed: () -> Unit = {},
    /** Opens a link of an answer (or a search started from it) in a new browser tab. */
    onOpenLink: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val colors = LocalSwaga.current
    val motionConfig = if (pluginSettings.textMotion) MotionConfig.from(pluginSettings) else null
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val storedConfig = remember { AiSecureStore.load(context) }
    var config by remember { mutableStateOf(storedConfig ?: AiProviders.defaults("openrouter")) }
    var saved by remember { mutableStateOf(storedConfig != null) }

    val session = AiChatRuntime.current(context)
    val archive = AiChatRuntime.archive
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var prompt by rememberSaveable { mutableStateOf("") }
    var includePageContext by rememberSaveable { mutableStateOf(false) }
    var attachment by remember { mutableStateOf<AiAttachment?>(null) }
    var attachError by remember { mutableStateOf<String?>(null) }
    var showModelPicker by remember { mutableStateOf(false) }
    var editingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var replyQuote by rememberSaveable { mutableStateOf<String?>(null) }
    var memoryEnabled by remember { mutableStateOf(archive.memoryEnabled) }
    var memoryText by remember { mutableStateOf(archive.memory) }
    var isTesting by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var catalogModels by remember { mutableStateOf(listOf("openrouter/free")) }
    var loadingModels by remember { mutableStateOf(false) }
    var modelSearch by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }
    val pageAvailable = !pageUrl.isNullOrBlank()

    val attachPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: "файл"
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Не удалось прочитать файл.")
                    AiAttachments.read(name, bytes).getOrThrow()
                }
            }
            attachment = result.getOrNull()
            attachError = result.exceptionOrNull()?.message
        }
    }

    // A selection from the page starts a fresh chat so its actions are shown on the empty screen.
    LaunchedEffect(selection) {
        if (!selection.isNullOrBlank()) AiChatRuntime.newChat()
    }

    // Editing and replying belong to one conversation: switching chats cancels them.
    LaunchedEffect(session.id) {
        editingIndex = null
        replyQuote = null
    }

    BackHandler(enabled = showSettings || showHistory) {
        showSettings = false
        showHistory = false
    }

    fun requestMemory(): String? = AiChatRuntime.archive.let { if (it.memoryEnabled) it.memory else null }

    /** Reads the open page only when the user switched "Страница" on; runs inside the generation, with a time limit. */
    fun pageProvider(): (suspend () -> String?)? {
        if (!includePageContext || !pageAvailable) return null
        val title = pageTitle.orEmpty()
        val url = pageUrl.orEmpty()
        return {
            val extracted = if (onRequestPageContext != null) withTimeoutOrNull(6_000L) {
                suspendCancellableCoroutine<String?> { continuation ->
                    onRequestPageContext.invoke { value -> if (continuation.isActive) continuation.resume(value) }
                }
            } else null
            buildString {
                append("Заголовок: ").append(title.take(160))
                append("\nURL: ").append(url.take(500))
                if (!extracted.isNullOrBlank()) append("\nСодержимое страницы:\n").append(extracted.take(7000))
                else append("\nТекст страницы получить не удалось; не делай вид, что прочитал её.")
            }
        }
    }

    fun sendNow(text: String) {
        if (session.busy) return
        if (config.apiKey.isBlank()) {
            error = "Сначала добавь API-ключ провайдера."
            showSettings = true
            return
        }
        if (config.model.isBlank()) {
            error = "Укажи ID модели."
            showSettings = true
            return
        }
        val edit = editingIndex
        val full = AiAttachments.compose(text, attachment)
        if (edit != null) {
            AiChatRuntime.editAndResend(context, config, session, edit, full, requestMemory(), pageProvider())
        } else {
            AiChatRuntime.send(context, config, session, full, requestMemory(), pageProvider(), replyQuote)
        }
        editingIndex = null
        replyQuote = null
        attachment = null
        attachError = null
        if (!selection.isNullOrBlank()) onSelectionUsed()
        prompt = ""
    }

    /** A chip: its request is sent at once; page chips switch the page context on for this request. */
    fun runSuggestion(suggestion: AiSuggestion) {
        if (session.busy) return
        if (suggestion.needsPage) includePageContext = true
        sendNow(suggestion.prompt)
    }

    val messageActions = MessageActions(
        onEdit = { i ->
            val message = session.messages.getOrNull(i)
            if (message != null && message.role == "user" && !session.busy) {
                editingIndex = i
                replyQuote = null
                prompt = message.content
            }
        },
        onReply = { i ->
            session.messages.getOrNull(i)?.let {
                replyQuote = AiChatRuntime.quoteOf(it.content)
                editingIndex = null
            }
        },
        onBranch = { i ->
            if (AiChatRuntime.branch(context, session, i) != null) prompt = ""
        },
        onContinue = {
            AiChatRuntime.continueLast(context, config, session, requestMemory(), pageProvider())
        },
        onDelete = { i ->
            AiChatRuntime.deleteMessage(context, session, i)
            if (editingIndex != null) {
                editingIndex = null
                prompt = ""
            }
        },
    )

    fun sendMessage() {
        val text = prompt.trim()
        if ((text.isNotEmpty() || attachment != null) && !session.busy) sendNow(text.ifEmpty { "Разбери прикреплённый файл." })
    }

    val linkHandler: (String) -> Unit = { link ->
        if (link.startsWith("swaga-search:")) {
            val query = java.net.URLDecoder.decode(link.removePrefix("swaga-search:"), "UTF-8")
            onOpenLink(query)
        } else onOpenLink(link)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.bg,
        contentColor = colors.text,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        scrimColor = Color.Black.copy(alpha = 0.58f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAiLinkHandler provides linkHandler) {
        Column(Modifier.fillMaxWidth().fillMaxHeight().navigationBarsPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = if (showSettings || showHistory) 4.dp else 22.dp, end = 6.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showSettings || showHistory) {
                    IconButton(onClick = { showSettings = false; showHistory = false }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад к чату", tint = colors.text)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            showSettings -> "Настройки"
                            showHistory -> "История"
                            else -> "Swaga AI"
                        },
                        color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    )
                    if (!showSettings && !showHistory) {
                        Text(
                            (if (saved) config.model else "Модель не настроена") + " ▾",
                            color = colors.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { if (saved) showModelPicker = true else { showSettings = true } },
                        )
                    }
                }
                if (!showSettings && !showHistory) {
                    IconButton(onClick = { showHistory = true }) {
                        Icon(Icons.Filled.Menu, contentDescription = "История чатов", tint = colors.text)
                    }
                    IconButton(onClick = { AiChatRuntime.newChat(); prompt = "" }) {
                        Icon(Icons.Filled.Add, contentDescription = "Новый чат", tint = colors.text)
                    }
                    IconButton(onClick = { showSettings = true; error = null }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Настройки ИИ", tint = colors.text)
                    }
                }
            }

            attachError?.let { Text(it, color = Color(0xFFE5766E), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp)) }
            when {
                showHistory -> AiHistoryPanel(
                    conversations = archive.conversations,
                    activeId = session.id,
                    onOpen = { chat -> AiChatRuntime.openChat(chat.id); prompt = ""; showHistory = false },
                    onRename = { chat, title -> AiChatRuntime.renameChat(context, chat.id, title) },
                    onDelete = { chat -> AiChatRuntime.deleteChat(context, chat.id) },
                    onNew = { AiChatRuntime.newChat(); prompt = ""; showHistory = false },
                    modifier = Modifier.weight(1f),
                )
                showSettings -> {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    AiBehaviorSection()
                    Text("ПАМЯТЬ SWAGA AI", color = colors.dim, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Использовать заметки в чатах", color = colors.text, fontSize = 12.sp)
                            Text("Память хранится локально и отправляется провайдеру только при включённом переключателе.", color = colors.dim, fontSize = 10.sp, lineHeight = 14.sp)
                        }
                        Switch(checked = memoryEnabled, onCheckedChange = {
                            memoryEnabled = it
                            AiChatRuntime.updateArchive(context) { stored -> stored.copy(memoryEnabled = it) }
                        })
                    }
                    OutlinedTextField(value = memoryText, onValueChange = { memoryText = it }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, label = { Text("Заметки для Swaga AI") }, placeholder = { Text("Например: предпочитаю краткие ответы…") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { AiChatRuntime.updateArchive(context) { stored -> stored.copy(memory = memoryText, memoryEnabled = memoryEnabled) }; testStatus = "Память сохранена на этом устройстве." }, modifier = Modifier.weight(1f)) { Text("Сохранить память") }
                        TextButton(onClick = { memoryText = ""; memoryEnabled = false; AiChatRuntime.updateArchive(context) { stored -> stored.copy(memory = "", memoryEnabled = false) } }) { Text("Очистить") }
                    }
                    Text("Провайдер модели", color = colors.dim, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                    AiProviders.all.forEach { preset ->
                        val selected = config.providerId == preset.id
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(if (selected) colors.selected else colors.surfaceHigh)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(preset.title, color = colors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                else TextButton(onClick = {
                                    config = AiProviders.defaults(preset.id)
                                    saved = false
                                    error = null
                                    testStatus = null
                                }) { Text("Выбрать", color = colors.accent) }
                            }
                            Text(preset.description, color = colors.dim, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }

                    Text("API-ключ", color = colors.dim, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                    OutlinedTextField(
                        value = config.apiKey,
                        onValueChange = { config = config.copy(apiKey = it); saved = false },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Вставь ключ выбранного провайдера") },
                        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = { TextButton(onClick = { keyVisible = !keyVisible }) { Text(if (keyVisible) "Скрыть" else "Показать") } },
                    )
                    val keyUrl = AiProviders.preset(config.providerId).keyUrl
                    if (keyUrl.isNotBlank()) {
                        TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(keyUrl))) } }) {
                            Text("Открыть страницу API-ключей ↗", color = colors.accent)
                        }
                    }

                    if (config.providerId == "custom") {
                        OutlinedTextField(
                            value = config.baseUrl,
                            onValueChange = { config = config.copy(baseUrl = it.trim()); saved = false },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Base URL (HTTPS)") },
                            placeholder = { Text("https://api.example.com/v1") },
                        )
                    }

                    Text("Модель", color = colors.dim, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                    OutlinedTextField(
                        value = config.model,
                        onValueChange = { config = config.copy(model = it); saved = false },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("ID модели") },
                    )
                    if (config.providerId != "custom" || config.baseUrl.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = {
                                    loadingModels = true
                                    scope.launch {
                                        runCatching {
                                            if (config.providerId == "openrouter") SwagaAiClient.loadOpenRouterFreeModels()
                                            else SwagaAiClient.loadProviderModels(config)
                                        }.onSuccess { catalogModels = it; error = null }
                                            .onFailure { error = it.message ?: "Не удалось загрузить список моделей." }
                                        loadingModels = false
                                    }
                                },
                                enabled = !loadingModels,
                            ) {
                                if (loadingModels) CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                                else Text(if (config.providerId == "openrouter") "Обновить бесплатный каталог" else "Загрузить модели API")
                            }
                            Text("${catalogModels.size} моделей", color = colors.dim, fontSize = 10.sp)
                        }
                        catalogModels.filter { modelSearch.isBlank() || it.contains(modelSearch, true) }.take(24).forEach { model ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.surfaceHigh)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(model, color = colors.text, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = { config = config.copy(model = model); saved = false }) { Text("Выбрать", color = colors.accent) }
                            }
                        }
                        if (catalogModels.size > 24) {
                            OutlinedTextField(value = modelSearch, onValueChange = { modelSearch = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Найти модель") })
                        }
                    }

                    Text("Бесплатный доступ зависит от провайдера, страны, модели и лимитов аккаунта. DeepSeek API напрямую может быть платным, но бесплатные DeepSeek-модели могут появляться в каталоге OpenRouter. API-ключи не встроены в приложение и не передаются разработчику.", color = colors.dim, fontSize = 11.sp, lineHeight = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                testStatus = null
                                error = null
                                isTesting = true
                                scope.launch {
                                    runCatching {
                                        SwagaAiClient.complete(config, listOf(AiChatMessage("user", "Ответь одним словом: готово")))
                                    }.onSuccess { testStatus = "Подключение работает. Ответ модели: ${it.take(80)}" }
                                        .onFailure { error = it.message ?: "Проверка не пройдена." }
                                    isTesting = false
                                }
                            },
                            enabled = !isTesting && config.apiKey.isNotBlank() && config.model.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (isTesting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            else Text("Проверить API")
                        }
                        if (testStatus != null) Icon(Icons.Filled.Check, contentDescription = "API доступен", tint = Color(0xFF36C98A))
                    }
                    testStatus?.let { Text(it, color = Color(0xFF36C98A), fontSize = 11.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                runCatching {
                                    require(config.apiKey.isNotBlank()) { "Добавь API-ключ." }
                                    require(config.model.isNotBlank()) { "Укажи ID модели." }
                                    if (config.providerId != "gemini") require(config.baseUrl.startsWith("https://", true)) { "Base URL должен использовать HTTPS." }
                                    AiSecureStore.save(context, config)
                                    saved = true
                                    error = null
                                    showSettings = false
                                }.onFailure { error = it.message }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        ) { Text(if (saved) "Сохранено" else "Сохранить настройки") }
                        OutlinedButton(onClick = { AiSecureStore.clear(context); config = AiProviders.defaults(config.providerId); saved = false; error = "Ключ и настройки удалены с устройства." }) { Text("Сбросить") }
                    }
                    error?.let { Text(it, color = Color(0xFFE27A72), fontSize = 12.sp) }
                    Text(
                        "Сообщения передаются выбранному ИИ-провайдеру по HTTPS. Не отправляй пароли и приватные ключи. Контекст открытой страницы передаётся только при включённом переключателе «Страница» в поле ввода.",
                        color = colors.dim, fontSize = 11.sp, lineHeight = 16.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    }
                }
                else -> AiChatView(
                    session = session,
                    prompt = prompt,
                    onPromptChange = { prompt = it },
                    pageAvailable = pageAvailable,
                    includePage = includePageContext,
                    onTogglePage = { includePageContext = !includePageContext },
                    onSend = ::sendMessage,
                    onStop = { AiChatRuntime.stop(session) },
                    onRegenerate = { AiChatRuntime.regenerate(context, config, session, requestMemory(), pageProvider()) },
                    suggestions = if (!selection.isNullOrBlank()) AiSuggestions.forSelection(selection) else AiSuggestions.forPage(pageUrl, pageTitle),
                    selection = selection,
                    onSuggestion = ::runSuggestion,
                    attachment = attachment,
                    onAttach = { attachError = null; attachPicker.launch(arrayOf("*/*")) },
                    onRemoveAttachment = { attachment = null; attachError = null },
                    editing = editingIndex != null,
                    replyQuote = replyQuote,
                    onCancelEdit = { editingIndex = null; prompt = "" },
                    onCancelReply = { replyQuote = null },
                    actions = messageActions,
                    motionConfig = motionConfig,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
        }
    }

    if (showModelPicker) {
        AiModelPicker(
            config = config,
            recent = AiModelHistory.recent(context),
            loadModels = {
                if (config.providerId == "openrouter") SwagaAiClient.loadOpenRouterFreeModels()
                else SwagaAiClient.loadProviderModels(config)
            },
            onPick = { model ->
                config = config.copy(model = model)
                AiSecureStore.save(context, config)
                AiModelHistory.remember(context, model)
                showModelPicker = false
            },
            onOpenSettings = { showModelPicker = false; showSettings = true },
            onDismiss = { showModelPicker = false },
        )
    }
}
