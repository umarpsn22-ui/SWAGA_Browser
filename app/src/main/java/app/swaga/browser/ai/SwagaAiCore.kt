package app.swaga.browser.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AiConfig(
    val providerId: String = "openrouter",
    val apiKey: String = "",
    val baseUrl: String = "https://openrouter.ai/api/v1",
    val model: String = "openrouter/free",
)

/** [replyTo] is a short quote of the message this one answers (shown above the text and sent to the model as context). */
data class AiChatMessage(
    val role: String,
    val content: String,
    val replyTo: String? = null,
    /** True for an answer that was cut short (stopped or broken connection); it can be continued. */
    val interrupted: Boolean = false,
)

data class AiProviderPreset(
    val id: String,
    val title: String,
    val baseUrl: String,
    val model: String,
    val keyUrl: String,
    val description: String,
    val geminiNative: Boolean = false,
)

object AiProviders {
    val all = listOf(
        AiProviderPreset(
            "openrouter", "OpenRouter · Free", "https://openrouter.ai/api/v1", "openrouter/free",
            "https://openrouter.ai/settings/keys",
            "Каталог бесплатных моделей, включая модели от NVIDIA, Google Gemma, DeepSeek и других авторов. Нужен ключ OpenRouter; ограничения и доступность зависят от модели.",
        ),
        AiProviderPreset(
            "gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-3.8-flash",
            "https://aistudio.google.com/api-keys",
            "У Gemini API есть бесплатный уровень для некоторых моделей. Квоты и доступность меняются; проверь условия в AI Studio.",
            geminiNative = true,
        ),
        AiProviderPreset(
            "groq", "Groq", "https://api.groq.com/openai/v1", "",
            "https://console.groq.com/keys",
            "Совместимый API с быстрым инференсом. Бесплатный доступ и лимиты зависят от текущего тарифа Groq.",
        ),
        AiProviderPreset(
            "deepseek", "DeepSeek", "https://api.deepseek.com", "deepseek-chat",
            "https://platform.deepseek.com/api_keys",
            "Официальный DeepSeek API. Использование тарифицируется по токенам, это не бесплатный безлимитный доступ.",
        ),
        AiProviderPreset(
            "custom", "Свой API · OpenAI-compatible", "", "",
            "",
            "Подойдёт для собственного сервера и сервисов с совместимым методом /chat/completions. Требуется HTTPS.",
        ),
    )

    fun preset(id: String) = all.firstOrNull { it.id == id } ?: all.first()
    fun defaults(id: String) = preset(id).let {
        AiConfig(providerId = it.id, baseUrl = it.baseUrl, model = it.model)
    }
}

object AiSecureStore {
    private const val ALIAS = "swaga_ai_config_v1"
    private const val FILE = "swaga-ai-config.bin"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    fun save(context: Context, config: AiConfig) {
        val json = JSONObject()
            .put("provider", config.providerId)
            .put("apiKey", config.apiKey)
            .put("baseUrl", config.baseUrl)
            .put("model", config.model)
            .toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        val data = ByteBuffer.allocate(4 + cipher.iv.size + encrypted.size)
            .putInt(cipher.iv.size).put(cipher.iv).put(encrypted).array()
        File(context.filesDir, FILE).writeBytes(data)
    }

    fun load(context: Context): AiConfig? = runCatching {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return null
        val b = ByteBuffer.wrap(file.readBytes())
        require(b.remaining() > 16)
        val ivSize = b.int
        require(ivSize in 12..16 && b.remaining() > ivSize)
        val iv = ByteArray(ivSize).also { b.get(it) }
        val encrypted = ByteArray(b.remaining()).also { b.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val json = JSONObject(cipher.doFinal(encrypted).toString(Charsets.UTF_8))
        AiConfig(
            providerId = json.optString("provider", "openrouter"),
            apiKey = json.optString("apiKey"),
            baseUrl = json.optString("baseUrl", "https://openrouter.ai/api/v1"),
            model = json.optString("model", "openrouter/free"),
        )
    }.getOrNull()

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS)
        }
    }
}
