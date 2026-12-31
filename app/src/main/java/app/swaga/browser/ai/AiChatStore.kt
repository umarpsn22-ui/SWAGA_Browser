package app.swaga.browser.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

 data class AiConversation(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<AiChatMessage>,
    /** Title of the chat this one was branched from, if any. */
    val branchOf: String? = null,
)

data class AiChatArchive(
    val conversations: List<AiConversation> = emptyList(),
    val memory: String = "",
    val memoryEnabled: Boolean = false,
)

object AiChatStore {
    private const val FILE = "swaga-ai-history.bin"
    private const val ALIAS = "swaga_ai_history_key_v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun load(context: Context): AiChatArchive = runCatching {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return AiChatArchive()
        val buffer = ByteBuffer.wrap(file.readBytes())
        val ivSize = buffer.int
        require(ivSize in 12..16 && buffer.remaining() > ivSize)
        val iv = ByteArray(ivSize).also { buffer.get(it) }
        val encrypted = ByteArray(buffer.remaining()).also { buffer.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val root = JSONObject(cipher.doFinal(encrypted).toString(Charsets.UTF_8))
        val chats = buildList {
            val array = root.optJSONArray("chats") ?: JSONArray()
            for (i in 0 until array.length()) {
                val chat = array.optJSONObject(i) ?: continue
                val messages = buildList {
                    val items = chat.optJSONArray("messages") ?: JSONArray()
                    for (j in 0 until items.length()) {
                        val item = items.optJSONObject(j) ?: continue
                        add(AiChatMessage(item.optString("role"), item.optString("content"), if (item.isNull("replyTo")) null else item.optString("replyTo").ifBlank { null }, item.optBoolean("interrupted", false)))
                    }
                }
                add(AiConversation(chat.optString("id"), chat.optString("title", "Чат"), chat.optLong("updatedAt"), messages, if (chat.isNull("branchOf")) null else chat.optString("branchOf").ifBlank { null }))
            }
        }
        AiChatArchive(chats, root.optString("memory"), root.optBoolean("memoryEnabled", false))
    }.getOrDefault(AiChatArchive())

    fun save(context: Context, archive: AiChatArchive) {
        val chats = JSONArray().apply {
            archive.conversations.take(100).forEach { chat ->
                val messages = JSONArray().apply { chat.messages.takeLast(100).forEach { put(JSONObject().put("role", it.role).put("content", it.content).apply { it.replyTo?.let { quote -> put("replyTo", quote) }; if (it.interrupted) put("interrupted", true) }) } }
                put(JSONObject().put("id", chat.id).put("title", chat.title).put("updatedAt", chat.updatedAt).put("messages", messages).apply { chat.branchOf?.let { origin -> put("branchOf", origin) } })
            }
        }
        val plain = JSONObject().put("chats", chats).put("memory", archive.memory.take(6000))
            .put("memoryEnabled", archive.memoryEnabled).toString().toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(plain)
        val bytes = ByteBuffer.allocate(4 + cipher.iv.size + encrypted.size).putInt(cipher.iv.size).put(cipher.iv).put(encrypted).array()
        File(context.filesDir, FILE).writeBytes(bytes)
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }
}