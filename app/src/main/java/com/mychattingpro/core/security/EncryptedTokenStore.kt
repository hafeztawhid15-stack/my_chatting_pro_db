package com.mychattingpro.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.tokenDataStore by preferencesDataStore(name = "mcp_secure_session")

data class StoredSession(
    val userId: String,
    val phoneE164: String,
    val displayName: String,
    val about: String,
    val avatarMediaId: String?,
    val accessToken: String,
    val refreshToken: String
)

/**
 * Stores access/refresh tokens and active session identity encrypted via
 * AndroidKeyStore AES-256-GCM inside Preferences DataStore.
 */
open class EncryptedTokenStore(private val context: Context) {

    private val keyAlias = "my_chatting_pro_session_aes_key"
    private val keyCipherPayload = stringPreferencesKey("encrypted_session_blob")
    private val keyOwnerMonitorCipher = stringPreferencesKey("encrypted_owner_key_blob")
    private val storeMutex = Mutex()
    private val keyLock = Any()

    @Volatile
    private var cachedSession: StoredSession? = null

    @Volatile
    private var hasLoadedSession = false

    private val _isSessionLoaded = MutableStateFlow(false)
    open val isSessionLoaded: StateFlow<Boolean> = _isSessionLoaded.asStateFlow()

    fun currentSessionOrNull(): StoredSession? = if (hasLoadedSession) cachedSession else null

    fun currentSessionIdOrNull(): String? {
        val token = currentSessionOrNull()?.accessToken ?: return null
        return extractJwtSessionId(token)
    }

    suspend fun getSessionId(): String? {
        val token = (currentSessionOrNull() ?: getSession())?.accessToken ?: return null
        return extractJwtSessionId(token)
    }

    private fun extractJwtSessionId(jwt: String): String? = runCatching {
        val parts = jwt.split(".")
        if (parts.size < 2) return null
        val payloadBytes = java.util.Base64.getUrlDecoder().decode(parts[1])
        val json = org.json.JSONObject(String(payloadBytes, Charsets.UTF_8))
        json.optString("sid").takeIf { it.isNotBlank() }
    }.getOrNull()

    open val sessionFlow: Flow<StoredSession?> = context.tokenDataStore.data.map { prefs ->
        val encoded = prefs[keyCipherPayload]
        if (encoded == null) {
            cachedSession = null
            hasLoadedSession = true
            _isSessionLoaded.value = true
            null
        } else {
            val parsed = decryptSession(encoded)
            if (parsed != null) {
                cachedSession = parsed
                hasLoadedSession = true
                _isSessionLoaded.value = true
                parsed
            } else {
                // Keep cached session if transient KeyStore error occurs while encrypted blob still exists
                hasLoadedSession = true
                _isSessionLoaded.value = true
                cachedSession
            }
        }
    }

    open suspend fun hasStoredSessionBlob(): Boolean = runCatching {
        context.tokenDataStore.data.first()[keyCipherPayload] != null
    }.getOrDefault(false)

    open suspend fun getSession(): StoredSession? {
        if (hasLoadedSession && cachedSession != null) return cachedSession
        return storeMutex.withLock {
            if (hasLoadedSession && cachedSession != null) return@withLock cachedSession
            sessionFlow.first()
        }
    }

    open suspend fun saveSession(session: StoredSession) {
        storeMutex.withLock {
            saveSessionLocked(session)
        }
    }

    private suspend fun saveSessionLocked(session: StoredSession) {
        val raw = listOf(
            session.userId,
            session.phoneE164,
            encodeField(session.displayName),
            encodeField(session.about),
            session.avatarMediaId ?: "",
            session.accessToken,
            session.refreshToken
        ).joinToString("|")

        val encrypted = encryptString(raw)
        cachedSession = session
        hasLoadedSession = true
        context.tokenDataStore.edit { prefs ->
            prefs[keyCipherPayload] = encrypted
        }
    }

    suspend fun updateTokens(accessToken: String, refreshToken: String) {
        storeMutex.withLock {
            val current = cachedSession ?: sessionFlow.first() ?: run {
                val blob = runCatching { context.tokenDataStore.data.first()[keyCipherPayload] }.getOrNull()
                blob?.let { decryptSession(it) }
            } ?: return@withLock
            saveSessionLocked(current.copy(accessToken = accessToken, refreshToken = refreshToken))
        }
    }

    open suspend fun updateUserProfile(displayName: String, about: String, avatarMediaId: String?) {
        storeMutex.withLock {
            val current = cachedSession ?: sessionFlow.first() ?: run {
                val blob = runCatching { context.tokenDataStore.data.first()[keyCipherPayload] }.getOrNull()
                blob?.let { decryptSession(it) }
            } ?: return@withLock
            saveSessionLocked(
                current.copy(
                    displayName = displayName,
                    about = about,
                    avatarMediaId = avatarMediaId
                )
            )
        }
    }

    open suspend fun saveOwnerKey(ownerKey: String?) {
        val trimmed = ownerKey?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            context.tokenDataStore.edit { it.remove(keyOwnerMonitorCipher) }
        } else {
            val encrypted = encryptString(trimmed)
            context.tokenDataStore.edit { it[keyOwnerMonitorCipher] = encrypted }
        }
    }

    open val hasOwnerKeyFlow: Flow<Boolean> = context.tokenDataStore.data.map { prefs ->
        !prefs[keyOwnerMonitorCipher].isNullOrBlank()
    }

    open suspend fun getOwnerKey(): String? {
        val prefs = context.tokenDataStore.data.first()
        val encoded = prefs[keyOwnerMonitorCipher] ?: return null
        return decryptPlainString(encoded)
    }

    open suspend fun clearSession() {
        storeMutex.withLock {
            cachedSession = null
            hasLoadedSession = true
            _isSessionLoaded.value = true
            context.tokenDataStore.edit { it.clear() }
        }
    }

    private fun getOrCreateKey(allowRecreate: Boolean = true): SecretKey? = synchronized(keyLock) {
        val backoffs = longArrayOf(0L, 60L, 150L, 300L, 600L)
        for (waitMs in backoffs) {
            if (waitMs > 0L) runCatching { Thread.sleep(waitMs) }
            val existing = runCatching {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (keyStore.containsAlias(keyAlias)) {
                    keyStore.getKey(keyAlias, null) as? SecretKey
                } else {
                    null
                }
            }.getOrNull()
            if (existing != null) return@synchronized existing
        }

        if (!allowRecreate) return@synchronized null

        return@synchronized runCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(keyAlias)) {
                (keyStore.getKey(keyAlias, null) as? SecretKey) ?: generateKeyStoreAesKey()
            } else {
                generateKeyStoreAesKey()
            }
        }.getOrElse { firstErr ->
            SafeLogger.w("EncryptedTokenStore", "KeyStore load failed: ${firstErr.javaClass.simpleName}")
            null
        }
    }

    private fun generateKeyStoreAesKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptString(plain: String): String = synchronized(keyLock) {
        val retryDelays = longArrayOf(0L, 100L, 250L)
        var lastErr: Exception? = null
        for (waitMs in retryDelays) {
            if (waitMs > 0L) runCatching { Thread.sleep(waitMs) }
            try {
                val key = getOrCreateKey(allowRecreate = true) ?: generateKeyStoreAesKey()
                return@synchronized performAesGcmEncrypt(plain, key)
            } catch (e: Exception) {
                lastErr = e
                SafeLogger.w("EncryptedTokenStore", "Encrypt attempt failed: ${e.javaClass.simpleName}")
            }
        }
        // Only recreate key if it is missing or permanently invalidated — never wipe on transient hiccups
        val shouldRecreate = lastErr is android.security.keystore.KeyPermanentlyInvalidatedException ||
            runCatching {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                !keyStore.containsAlias(keyAlias)
            }.getOrDefault(false)
        if (shouldRecreate) {
            runCatching {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (keyStore.containsAlias(keyAlias)) {
                    keyStore.deleteEntry(keyAlias)
                }
            }
            return@synchronized performAesGcmEncrypt(plain, generateKeyStoreAesKey())
        }
        throw lastErr ?: IllegalStateException("KeyStore encryption failed")
    }

    private fun performAesGcmEncrypt(plain: String, key: SecretKey): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        return "$ivB64:$dataB64"
    }

    private fun decryptPlainString(encoded: String): String? = synchronized(keyLock) {
        val parts = encoded.split(":", limit = 2)
        if (parts.size != 2) return null
        val backoffs = longArrayOf(0L, 100L, 250L, 500L)
        for (waitMs in backoffs) {
            if (waitMs > 0L) runCatching { Thread.sleep(waitMs) }
            try {
                val key = getOrCreateKey(allowRecreate = false) ?: continue
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                return@synchronized String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            } catch (e: Exception) {
                SafeLogger.e("EncryptedTokenStore", "Decrypt attempt failed", e.javaClass.simpleName)
            }
        }
        return@synchronized null
    }

    private fun decryptSession(encoded: String): StoredSession? {
        return try {
            val plain = decryptPlainString(encoded) ?: return null
            val fields = plain.split("|")
            if (fields.size < 7) return null
            StoredSession(
                userId = fields[0],
                phoneE164 = fields[1],
                displayName = decodeField(fields[2]),
                about = decodeField(fields[3]),
                avatarMediaId = fields[4].ifEmpty { null },
                accessToken = fields[5],
                refreshToken = fields[6]
            )
        } catch (e: Exception) {
            SafeLogger.e("EncryptedTokenStore", "Failed to decrypt session", e.javaClass.simpleName)
            null
        }
    }

    private fun encodeField(value: String): String =
        Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun decodeField(value: String): String =
        String(Base64.decode(value, Base64.NO_WRAP), Charsets.UTF_8)
}
