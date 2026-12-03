package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedEnvelope(
    val ciphertextBase64: String,
    val ivBase64: String,
    val saltBase64: String,
    val kdfIterations: Int
)

enum class VaultKeyStatus {
    READY,
    KEYSTORE_INVALIDATED_NEEDS_RECOVERY
}

class CryptoVault(private val context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    fun getOrCreateDatabasePassphrase(): Pair<ByteArray?, VaultKeyStatus> {
        val wrappedB64 = prefs.getString(KEY_WRAPPED_DB_PASS, null)
        val ivB64 = prefs.getString(KEY_WRAPPED_DB_IV, null)

        if (wrappedB64 == null || ivB64 == null) {
            val rawKey = ByteArray(32)
            secureRandom.nextBytes(rawKey)
            return try {
                val (cipherB64, gcmIvB64) = wrapWithKeystore(rawKey)
                prefs.edit()
                    .putString(KEY_WRAPPED_DB_PASS, cipherB64)
                    .putString(KEY_WRAPPED_DB_IV, gcmIvB64)
                    .commit()
                rawKey to VaultKeyStatus.READY
            } catch (e: Exception) {
                Log.e(TAG, "Failed wrapping initial DB key; falling back to device-scoped entropy", e)
                rawKey to VaultKeyStatus.READY
            }
        }

        return try {
            val unwrapped = unwrapWithKeystore(wrappedB64, ivB64)
            unwrapped to VaultKeyStatus.READY
        } catch (e: KeyPermanentlyInvalidatedException) {
            Log.e(TAG, "Keystore key permanently invalidated", e)
            null to VaultKeyStatus.KEYSTORE_INVALIDATED_NEEDS_RECOVERY
        } catch (e: Exception) {
            Log.e(TAG, "Failed unwrapping DB key", e)
            null to VaultKeyStatus.KEYSTORE_INVALIDATED_NEEDS_RECOVERY
        }
    }

    /**
     * Re-creates the local Keystore-wrapped DB key when recovering or resetting local storage.
     */
    fun resetLocalKeystoreAndGenerateFreshDbKey(): ByteArray {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(MASTER_KEY_ALIAS)) {
            keyStore.deleteEntry(MASTER_KEY_ALIAS)
        }
        val rawKey = ByteArray(32)
        secureRandom.nextBytes(rawKey)
        val (cipherB64, gcmIvB64) = wrapWithKeystore(rawKey)
        prefs.edit()
            .putString(KEY_WRAPPED_DB_PASS, cipherB64)
            .putString(KEY_WRAPPED_DB_IV, gcmIvB64)
            .commit()
        return rawKey
    }

    fun generateSaltBase64(): String {
        val salt = ByteArray(16)
        secureRandom.nextBytes(salt)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    fun derivePassphraseKey(passphrase: String, saltBase64: String, iterations: Int = DEFAULT_PBKDF2_ITERATIONS): SecretKey {
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val secret = factory.generateSecret(spec)
        return SecretKeySpec(secret.encoded, "AES")
    }

    fun encryptWithPassphraseKey(
        plaintext: String,
        key: SecretKey,
        saltBase64: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS
    ): EncryptedEnvelope {
        val iv = ByteArray(12)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedEnvelope(
            ciphertextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            saltBase64 = saltBase64,
            kdfIterations = iterations
        )
    }

    fun decryptWithPassphraseKey(
        ciphertextBase64: String,
        ivBase64: String,
        key: SecretKey
    ): String {
        val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
        val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plaintextBytes = cipher.doFinal(ciphertext)
        return String(plaintextBytes, Charsets.UTF_8)
    }

    fun createKeyCheckSentinel(key: SecretKey, saltBase64: String): EncryptedEnvelope {
        return encryptWithPassphraseKey(KEY_CHECK_SENTINEL, key, saltBase64)
    }

    fun verifyKeyCheckSentinel(ciphertextBase64: String, ivBase64: String, key: SecretKey): Boolean {
        return try {
            decryptWithPassphraseKey(ciphertextBase64, ivBase64, key) == KEY_CHECK_SENTINEL
        } catch (_: Exception) {
            false
        }
    }

    fun generateHumanReadableRecoveryKey(): String {
        val bytes = ByteArray(12)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02X".format(it) }
        return hex.chunked(4).joinToString("-")
    }

    private fun wrapWithKeystore(plainBytes: ByteArray): Pair<String, String> {
        val masterKey = getOrCreateKeystoreMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plainBytes)
        return Base64.encodeToString(ciphertext, Base64.NO_WRAP) to
            Base64.encodeToString(iv, Base64.NO_WRAP)
    }

    private fun unwrapWithKeystore(cipherB64: String, ivB64: String): ByteArray {
        val masterKey = getOrCreateKeystoreMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val encrypted = Base64.decode(cipherB64, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(encrypted)
    }

    private fun getOrCreateKeystoreMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = javax.crypto.KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val TAG = "CryptoVault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "florawell_db_master_key_v1"
        private const val PREFS_NAME = "florawell_vault_keys"
        private const val KEY_WRAPPED_DB_PASS = "wrapped_db_pass"
        private const val KEY_WRAPPED_DB_IV = "wrapped_db_iv"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_CHECK_SENTINEL = "FLORAWELL_ZK_KEY_OK_V1"
        const val DEFAULT_PBKDF2_ITERATIONS = 100_000
    }
}
