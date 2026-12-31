package app.swaga.browser.vpn

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object VpnConfigStore {
    private const val ALIAS = "swaga_vpn_config_v1"
    private const val FILE = "swaga-vpn-profile.bin"
    private const val PREFS = "swaga_vpn_profile_meta"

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

    private fun file(context: Context, id: String) = File(context.filesDir, "swaga-vpn-$id.bin")

    private fun encrypt(config: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(config.toByteArray(Charsets.UTF_8))
        return ByteBuffer.allocate(4 + cipher.iv.size + encrypted.size)
            .putInt(cipher.iv.size).put(cipher.iv).put(encrypted).array()
    }

    private fun decrypt(bytes: ByteArray): String? {
        val b = ByteBuffer.wrap(bytes)
        if (b.remaining() < 5) return null
        val size = b.int
        if (size !in 12..16 || b.remaining() <= size) return null
        val iv = ByteArray(size).also { b.get(it) }
        val encrypted = ByteArray(b.remaining()).also { b.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
    }

    fun save(context: Context, id: String, config: String) {
        file(context, id).writeBytes(encrypt(config))
    }

    fun load(context: Context, id: String): String? {
        val f = file(context, id)
        return if (f.isFile) decrypt(f.readBytes()) else null
    }

    fun delete(context: Context, id: String) {
        file(context, id).delete()
    }

    /** The single profile of earlier versions, if it still exists (decrypted), so it can be moved into the new list once. */
    fun takeLegacy(context: Context): String? {
        val f = File(context.filesDir, FILE)
        if (!f.isFile) return null
        val raw = runCatching { decrypt(f.readBytes()) }.getOrNull()
        f.delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        return raw
    }
}
