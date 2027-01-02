package com.example.paintmusic.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class StoredAuthSession(
    val accountId: String,
    val cookie: String,
    val expiresAtEpochMs: Long,
    val sessionIndex: Int = 0,
    val pageId: String? = null,
    val avatarUrl: String? = null,
    val visitorData: String? = null,
    val cacheId: String = UUID.randomUUID().toString(),
    val userId: String? = null,
    val accountName: String? = null,
    val accountHandle: String? = null,
    val accountEmail: String? = null,
) {
    override fun toString(): String =
        "StoredAuthSession(accountId=$accountId, expiresAtEpochMs=$expiresAtEpochMs, sessionIndex=$sessionIndex, hasPageId=${!pageId.isNullOrBlank()}, hasUserId=${!userId.isNullOrBlank()}, hasProfile=${!accountName.isNullOrBlank() || !avatarUrl.isNullOrBlank()})"
}

/**
 * Almacén cifrado de sesión de YouTube Music respaldado por Android Keystore (AES-256-GCM).
 * Compatible desde API 24 sin dependencias externas. Nunca registra cookies ni credenciales.
 */
internal class AndroidSessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun save(session: StoredAuthSession): Boolean = runCatching {
        val payload = JSONObject()
            .put("accountId", session.accountId)
            .put("cookie", session.cookie)
            .put("expiresAtEpochMs", session.expiresAtEpochMs)
            .put("sessionIndex", session.sessionIndex)
            .put("cacheId", session.cacheId.ifBlank { UUID.randomUUID().toString() })
            .apply {
                if (!session.pageId.isNullOrBlank()) put("pageId", session.pageId)
                session.avatarUrl?.let { put("avatarUrl", it) }
                if (!session.visitorData.isNullOrBlank()) put("visitorData", session.visitorData)
                if (!session.userId.isNullOrBlank()) put("userId", session.userId)
                if (!session.accountName.isNullOrBlank()) put("accountName", session.accountName)
                if (!session.accountHandle.isNullOrBlank()) put("accountHandle", session.accountHandle)
                if (!session.accountEmail.isNullOrBlank()) put("accountEmail", session.accountEmail)
            }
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

        val encoded = Base64.encodeToString(blob, Base64.NO_WRAP)
        prefs.edit().putString(KEY_SESSION_BLOB, encoded).apply()
        true
    }.onFailure {
        Log.w(TAG, "No se pudo guardar la sesión cifrada")
    }.getOrDefault(false)

    @Synchronized
    fun load(): StoredAuthSession? {
        val encoded = prefs.getString(KEY_SESSION_BLOB, null) ?: return null
        return runCatching {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(blob)
            val ivSize = buffer.int
            if (ivSize <= 0 || ivSize > 32 || buffer.remaining() <= 16) {
                clear()
                return null
            }
            val iv = ByteArray(ivSize).also(buffer::get)
            val encrypted = ByteArray(buffer.remaining()).also(buffer::get)

            val key = getExistingKey() ?: run {
                clear()
                return null
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(encrypted)
            val jsonText = String(plainBytes, Charsets.UTF_8)
            plainBytes.fill(0)

            val json = JSONObject(jsonText)
            val accountId = json.optString("accountId", "").takeIf { it.isNotBlank() } ?: return null
            val cookie = json.optString("cookie", "").takeIf { it.isNotBlank() } ?: return null
            val expiresAt = json.optLong("expiresAtEpochMs", 0L)
            val sessionIndex = json.optInt("sessionIndex", 0)
            val pageId = json.optString("pageId", "").takeIf { it.isNotBlank() }
            val visitorData = json.optString("visitorData", "").takeIf { it.isNotBlank() }
            val cacheId = json.optString("cacheId", "").takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString()
            val userId = json.optString("userId", "").takeIf { it.isNotBlank() }
            val accountName = json.optString("accountName", "").takeIf { it.isNotBlank() }
            val accountHandle = json.optString("accountHandle", "").takeIf { it.isNotBlank() }
            val accountEmail = json.optString("accountEmail", "").takeIf { it.isNotBlank() }

            StoredAuthSession(
                accountId = accountId,
                cookie = cookie,
                expiresAtEpochMs = expiresAt,
                sessionIndex = sessionIndex,
                pageId = pageId,
                avatarUrl = profilePhotoUrl(json.optString("avatarUrl", "")),
                visitorData = visitorData,
                cacheId = cacheId,
                userId = userId,
                accountName = accountName,
                accountHandle = accountHandle,
                accountEmail = accountEmail,
            )
        }.onFailure {
            Log.w(TAG, "Sesión cifrada inválida o clave rotada; limpiando registro")
            clear()
        }.getOrNull()
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_SESSION_BLOB).apply()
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
        private const val TAG = "AndroidSessionStore"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "paintmusic_ytm_session_v1"
        private const val PREFS_NAME = "paint_music_auth_secure"
        private const val KEY_SESSION_BLOB = "ytm_session_blob"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}
