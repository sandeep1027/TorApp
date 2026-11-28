package com.torapp.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts API keys and tokens with an AES key that never leaves the Android
 * Keystore. Values copied to another device cannot be decrypted there.
 */
class SecretBox {
    private val sealed = HashMap<String, String>()

    /** Null if the keystore fails; the caller must not store the plain text. */
    @Synchronized
    fun seal(plain: String): String? {
        if (plain.isEmpty()) return ""
        sealed[plain]?.let { return it }
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val bytes = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.onFailure { Log.w(TAG, "could not encrypt a setting", it) }
            .getOrNull()
            ?.also { sealed[plain] = it }
    }

    /** Values saved by older versions have no prefix and are returned as they are. */
    @Synchronized
    fun open(stored: String): String {
        if (!stored.startsWith(PREFIX)) return stored
        return runCatching {
            val bytes = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key(),
                GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES),
            )
            val plain = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
                .toString(Charsets.UTF_8)
            sealed[plain] = stored
            plain
        }.onFailure { Log.w(TAG, "could not decrypt a setting", it) }
            .getOrDefault("")
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val TAG = "TorAppSecrets"
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "torapp_settings"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFIX = "enc1:"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
