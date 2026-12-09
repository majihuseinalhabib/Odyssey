package com.odyssey.data.secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Menyimpan kunci API terenkripsi AES-GCM. Kunci enkripsinya ada di Android Keystore
 * (tidak bisa dikeluarkan dari HP), dan teks terenkripsinya di SharedPreferences privat.
 * Kunci API tidak pernah ditulis ke log, database, atau cadangan.
 */
@Singleton
class ApiKeyStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("odyssey_keys", Context.MODE_PRIVATE)

    fun has(providerId: String): Boolean = prefs.contains(prefKey(providerId))

    fun put(providerId: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(prefKey(providerId), Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    /** Null bila belum ada kunci, atau bila kunci tidak bisa dibuka lagi (misalnya setelah reset keamanan HP). */
    fun get(providerId: String): String? {
        val text = prefs.getString(prefKey(providerId), null) ?: return null
        return try {
            val sealed = Base64.decode(text, Base64.NO_WRAP)
            val iv = sealed.copyOfRange(0, IV_BYTES)
            val body = sealed.copyOfRange(IV_BYTES, sealed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    fun remove(providerId: String) {
        prefs.edit().remove(prefKey(providerId)).apply()
    }

    private fun prefKey(providerId: String) = "key_$providerId"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "odyssey_api_key_wrapper"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
