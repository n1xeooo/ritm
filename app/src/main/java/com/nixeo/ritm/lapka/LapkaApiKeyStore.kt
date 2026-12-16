package com.nixeo.ritm.lapka

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Stores the developer key encrypted with an AES key held by Android Keystore.
 * The key is entered on the device; it is not written into source code or BuildConfig.
 * This protects it at rest, but no client-side storage can make an API key impossible
 * to extract from a rooted/compromised device while the app is using it.
 */
class LapkaApiKeyStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveApiKey(apiKey: String) {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            "Encrypted API-key storage requires Android 6.0 (API 23) or newer."
        }
        val cleanKey = apiKey.trim()
        require(cleanKey.startsWith("lpk_live_") && cleanKey.length > 12) {
            "Проверь API-ключ: он должен начинаться с lpk_live_."
        }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encrypted = cipher.doFinal(cleanKey.toByteArray(Charsets.UTF_8))
        preferences.edit()
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_CIPHER_TEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun getApiKey(): String? {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            "Encrypted API-key storage requires Android 6.0 (API 23) or newer."
        }
        val ivText = preferences.getString(KEY_IV, null) ?: return null
        val cipherText = preferences.getString(KEY_CIPHER_TEXT, null) ?: return null

        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                javax.crypto.spec.GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (error: Exception) {
            throw IllegalStateException("Не удалось расшифровать API-ключ. Удали его и добавь заново.", error)
        }
    }

    fun clearApiKey() {
        preferences.edit().remove(KEY_IV).remove(KEY_CIPHER_TEXT).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "ritm_lapka_secure"
        private const val KEY_IV = "lapka_key_iv"
        private const val KEY_CIPHER_TEXT = "lapka_key_ciphertext"
        private const val KEY_ALIAS = "ritm_lapka_api_key_aes"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
