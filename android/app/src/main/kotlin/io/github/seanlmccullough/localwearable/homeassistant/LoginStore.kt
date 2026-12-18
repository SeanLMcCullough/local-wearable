package io.github.seanlmccullough.localwearable.homeassistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the login encrypted with a key that never leaves Android's Keystore, so a copy of the
 * file is useless on its own. It lives outside backups: a new phone needs a new login.
 */
class LoginStore(
    context: Context,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "home-assistant-login"))
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val lock = Mutex()

    suspend fun load(): Login? =
        locked {
            if (!file.baseFile.exists()) return@locked null
            try {
                val data = file.readFully()
                val cipher = Cipher.getInstance(CIPHER)
                cipher.init(Cipher.DECRYPT_MODE, key() ?: return@locked null, GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
                val json = JSONObject(String(cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)))
                Login(json.getString("address"), json.getString("token"))
            } catch (_: GeneralSecurityException) {
                null // Android discarded the key, so the login can't be recovered.
            } catch (_: JSONException) {
                null
            } catch (_: IOException) {
                null
            }
        }

    suspend fun save(login: Login): Unit =
        locked {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key() ?: createKey())
            val json = JSONObject().put("address", login.address).put("token", login.token)
            val encrypted = cipher.doFinal(json.toString().toByteArray())
            val stream = file.startWrite()
            try {
                stream.write(cipher.iv + encrypted)
                file.finishWrite(stream)
            } catch (e: IOException) {
                file.failWrite(stream)
                throw e
            }
        }

    suspend fun clear(): Unit =
        locked {
            file.delete()
            keyStore.deleteEntry(KEY)
        }

    private suspend fun <T> locked(block: () -> T): T = lock.withLock { withContext(Dispatchers.IO) { block() } }

    private fun key() = keyStore.getKey(KEY, null) as SecretKey?

    private fun createKey(): SecretKey {
        val spec =
            KeyGenParameterSpec
                .Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val KEY = "home-assistant-login"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
