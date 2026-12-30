package com.example.paintmusic.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.paintcore.UserSourceEntry
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class StoredUserSources(
    val enabled: Boolean = false,
    val sources: List<UserSourceEntry> = emptyList(),
)

/**
 * Almacén cifrado de fuentes externas de audio respaldado por Android Keystore (AES-256-GCM).
 * Las URLs pueden contener tokens privados: nunca se registran en logs ni se exponen a la UI.
 */
internal class AndroidUserSourcesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun save(config: StoredUserSources): Boolean = runCatching {
        val array = JSONArray()
        for (source in config.sources) {
            array.put(
                JSONObject()
                    .put("id", source.id)
                    .put("name", source.name)
                    .put("url", source.url)
                    .put("enabled", source.enabled)
                    .put("allowDownloads", source.allowDownloads),
            )
        }
        val payload = JSONObject()
            .put("enabled", config.enabled)
            .put("sources", array)
            .toString()
            .toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(payload)
        payload.fill(0)

        val blob = ByteBuffer.allocate(4 + iv.size + encrypted.size)
            .putInt(iv.size)
            .put(iv)
            .put(encrypted)
            .array()

        prefs.edit().putString(KEY_SOURCES_BLOB, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
        true
    }.onFailure {
        Log.w(TAG, "No se pudieron guardar las fuentes externas cifradas")
    }.getOrDefault(false)

    @Synchronized
    fun load(): StoredUserSources {
        val encoded = prefs.getString(KEY_SOURCES_BLOB, null) ?: return StoredUserSources()
        return runCatching {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(blob)
            val ivSize = buffer.int
            if (ivSize <= 0 || ivSize > 32 || buffer.remaining() <= 16) {
                clear()
                return StoredUserSources()
            }
            val iv = ByteArray(ivSize).also(buffer::get)
            val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
            val key = getExistingKey() ?: run {
                clear()
                return StoredUserSources()
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(encrypted)
            val jsonText = String(plainBytes, Charsets.UTF_8)
            plainBytes.fill(0)

            val json = JSONObject(jsonText)
            val enabled = json.optBoolean("enabled", false)
            val array = json.optJSONArray("sources") ?: JSONArray()
            val sources = buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = item.optString("name").takeIf { it.isNotBlank() } ?: id
                    val url = item.optString("url").takeIf { it.isNotBlank() } ?: continue
                    add(
                        UserSourceEntry(
                            id = id,
                            name = name,
                            url = url,
                            enabled = item.optBoolean("enabled", true),
                            allowDownloads = item.optBoolean("allowDownloads", false),
                        ),
                    )
                }
            }
            StoredUserSources(enabled = enabled, sources = sources)
        }.onFailure {
            Log.w(TAG, "Fuentes cifradas inválidas o clave rotada; limpiando registro")
            clear()
        }.getOrDefault(StoredUserSources())
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_SOURCES_BLOB).apply()
    }

    private fun getExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val TAG = "AndroidUserSourcesStore"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "paintmusic_user_sources_v1"
        private const val PREFS_NAME = "paint_music_sources_secure"
        private const val KEY_SOURCES_BLOB = "user_sources_blob"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}
