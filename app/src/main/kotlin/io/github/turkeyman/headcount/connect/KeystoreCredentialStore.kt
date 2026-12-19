package io.github.turkeyman.headcount.connect

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.turkeyman.headcount.core.serve.CredentialStore
import io.github.turkeyman.headcount.core.serve.Credentials
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps a remembered sign-in between runs. The credentials are encrypted with a key that lives in the Android
 * keystore and cannot leave this device; what is written to the app's private preferences is only the ciphertext.
 * Anything that cannot be read back (a restored backup, a key the system has dropped) counts as not signed in.
 */
class KeystoreCredentialStore(context: Context) : CredentialStore {
    private val preferences = context.getSharedPreferences("credentials", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    override fun load(origin: String): Credentials? = try {
        val sealed = Base64.decode(preferences.getString(origin, null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV_BYTES)) }
        Json.decodeFromString(Credentials.serializer(), cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES).decodeToString())
    } catch (_: Exception) { null }

    override fun save(origin: String, credentials: Credentials) {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
            val sealed = cipher.iv + cipher.doFinal(Json.encodeToString(Credentials.serializer(), credentials).encodeToByteArray())
            preferences.edit().putString(origin, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
        } catch (_: Exception) {
            // A device that cannot keep it safely does not keep it: the sign-in then lasts for this run only.
            clear(origin)
        }
    }

    override fun clear(origin: String) { preferences.edit().remove(origin).apply() }

    private companion object {
        const val ALIAS = "headcount.credentials"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
