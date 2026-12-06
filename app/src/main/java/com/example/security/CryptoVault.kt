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
    KEYSTORE_INVALIDATED_NEEDS_RECOVERY,
    KEYSTORE_UNAVAILABLE
}

interface Base64Codec {
    fun encode(bytes: ByteArray): String
    fun decode(encoded: String): ByteArray
}

object AndroidBase64Codec : Base64Codec {
    override fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    override fun decode(encoded: String): ByteArray = Base64.decode(encoded, Base64.NO_WRAP)
}

data class BackupHeader(
    val kdfSaltBase64: String,
    val kdfIterations: Int,
    val keyCheckCiphertext: String,
    val keyCheckIv: String
)

data class EncryptedBackupRecord(
    val recordId: String,
    val ciphertextBase64: String,
    val ivBase64: String,
    val legacySaltBase64: String? = null,
    val legacyKdfIterations: Int? = null
)

data class RestoreWithPolicyResult(
    val records: List<Pair<String, String>>,
    val needsReencryptionTo600k: Boolean,
    val detectedIterations: Int
)

/**
 * Pure JVM/JCE passphrase cryptography utilities for opt-in zero-knowledge cloud backup.
 * Derives ONE master key per backup (single salt + kdfIterations in the backup header) with
 * a random 12-byte IV per record, while retaining read support for legacy per-doc-salt records.
 */
object PassphraseCrypto {
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_CHECK_SENTINEL = "FLORAWELL_ZK_KEY_OK_V1"
    const val MIN_NEW_BACKUP_KDF_ITERATIONS = 600_000
    const val MAX_BACKUP_KDF_ITERATIONS = 1_000_000
    const val DEFAULT_PBKDF2_ITERATIONS = MIN_NEW_BACKUP_KDF_ITERATIONS
    val LEGACY_ALLOWED_KDF_ITERATIONS: Set<Int> = setOf(100_000, 310_000)

    enum class KdfHeaderStatus {
        CURRENT_FLOOR,
        LEGACY_NEEDS_REENCRYPT,
        REJECT_SUSPECTED_TAMPER
    }

    class KdfTamperingException(message: String) : java.security.GeneralSecurityException(message)

    private val secureRandom = SecureRandom()

    fun validateHeaderIterationsForWrite(iterations: Int) {
        require(iterations in MIN_NEW_BACKUP_KDF_ITERATIONS..MAX_BACKUP_KDF_ITERATIONS) {
            "New backup KDF iterations ($iterations) rejected: must be between $MIN_NEW_BACKUP_KDF_ITERATIONS and $MAX_BACKUP_KDF_ITERATIONS."
        }
    }

    fun classifyIterationsForRead(iterations: Int): KdfHeaderStatus = when {
        iterations in MIN_NEW_BACKUP_KDF_ITERATIONS..MAX_BACKUP_KDF_ITERATIONS -> KdfHeaderStatus.CURRENT_FLOOR
        iterations in LEGACY_ALLOWED_KDF_ITERATIONS -> KdfHeaderStatus.LEGACY_NEEDS_REENCRYPT
        else -> KdfHeaderStatus.REJECT_SUSPECTED_TAMPER
    }

    fun generateSaltBase64(codec: Base64Codec = AndroidBase64Codec): String {
        val salt = ByteArray(16)
        secureRandom.nextBytes(salt)
        return codec.encode(salt)
    }

    fun derivePassphraseKey(
        passphrase: String,
        saltBase64: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        codec: Base64Codec = AndroidBase64Codec
    ): SecretKey {
        val salt = codec.decode(saltBase64)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val secret = factory.generateSecret(spec)
        return SecretKeySpec(secret.encoded, "AES")
    }

    fun createBackupHeader(
        passphrase: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        codec: Base64Codec = AndroidBase64Codec
    ): Pair<SecretKey, BackupHeader> {
        validateHeaderIterationsForWrite(iterations)
        val salt = generateSaltBase64(codec)
        val masterKey = derivePassphraseKey(passphrase, salt, iterations, codec)
        val checkEnv = createKeyCheckSentinel(masterKey, salt, iterations, codec)
        return masterKey to BackupHeader(
            kdfSaltBase64 = salt,
            kdfIterations = iterations,
            keyCheckCiphertext = checkEnv.ciphertextBase64,
            keyCheckIv = checkEnv.ivBase64
        )
    }

    fun hmacOpaqueId(key: SecretKey, domainIdentifier: String): String {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.encoded, "HmacSHA256"))
        val digest = mac.doFinal(domainIdentifier.toByteArray(Charsets.UTF_8))
        return "rec_" + digest.take(16).joinToString("") { "%02x".format(it) }
    }

    fun encryptWithPassphraseKey(
        plaintext: String,
        key: SecretKey,
        saltBase64: String = "",
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        codec: Base64Codec = AndroidBase64Codec
    ): EncryptedEnvelope {
        val iv = ByteArray(12)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedEnvelope(
            ciphertextBase64 = codec.encode(encrypted),
            ivBase64 = codec.encode(iv),
            saltBase64 = saltBase64,
            kdfIterations = iterations
        )
    }

    fun encryptRecordWithMasterKey(
        plaintext: String,
        masterKey: SecretKey,
        codec: Base64Codec = AndroidBase64Codec
    ): EncryptedEnvelope = encryptWithPassphraseKey(plaintext, masterKey, "", DEFAULT_PBKDF2_ITERATIONS, codec)

    fun decryptWithPassphraseKey(
        ciphertextBase64: String,
        ivBase64: String,
        key: SecretKey,
        codec: Base64Codec = AndroidBase64Codec
    ): String {
        val iv = codec.decode(ivBase64)
        val ciphertext = codec.decode(ciphertextBase64)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plaintextBytes = cipher.doFinal(ciphertext)
        return String(plaintextBytes, Charsets.UTF_8)
    }

    /**
     * Enforces KDF policy on backup header and per-record iterations:
     * - >= 600,000 (up to 1,000,000): valid current standard.
     * - 100,000 or 310,000: accepted ONLY as known legacy values; flags [RestoreWithPolicyResult.needsReencryptionTo600k].
     * - Any other iteration count: throws [KdfTamperingException] (possible downgrade/tampering).
     */
    fun restoreBackupWithPolicy(
        passphrase: String,
        header: BackupHeader,
        records: List<EncryptedBackupRecord>,
        codec: Base64Codec = AndroidBase64Codec
    ): RestoreWithPolicyResult {
        val headerStatus = classifyIterationsForRead(header.kdfIterations)
        if (headerStatus == KdfHeaderStatus.REJECT_SUSPECTED_TAMPER) {
            throw KdfTamperingException(
                "Warning: Backup header KDF iterations (${header.kdfIterations}) is unrecognized or below the 600,000 security floor (possible tampering). Restore aborted."
            )
        }
        var needsReencryption = headerStatus == KdfHeaderStatus.LEGACY_NEEDS_REENCRYPT

        val masterKey = derivePassphraseKey(passphrase, header.kdfSaltBase64, header.kdfIterations, codec)
        if (!verifyKeyCheckSentinel(header.keyCheckCiphertext, header.keyCheckIv, masterKey, codec)) {
            throw java.security.GeneralSecurityException("Recovery passphrase did not match backup header sentinel.")
        }
        val keyCache = mutableMapOf("${header.kdfSaltBase64}:${header.kdfIterations}" to masterKey)
        val decrypted = records.map { rec ->
            val recSalt = rec.legacySaltBase64?.takeIf { it.isNotBlank() }
            val recIter = rec.legacyKdfIterations ?: header.kdfIterations
            val recStatus = classifyIterationsForRead(recIter)
            if (recStatus == KdfHeaderStatus.REJECT_SUSPECTED_TAMPER) {
                throw KdfTamperingException(
                    "Warning: Backup record ${rec.recordId} KDF iterations ($recIter) is unrecognized (possible tampering). Restore aborted."
                )
            }
            if (recStatus == KdfHeaderStatus.LEGACY_NEEDS_REENCRYPT || recSalt != null) {
                needsReencryption = true
            }
            val recKey = if (recSalt == null || (recSalt == header.kdfSaltBase64 && recIter == header.kdfIterations)) {
                masterKey
            } else {
                keyCache.getOrPut("$recSalt:$recIter") {
                    derivePassphraseKey(passphrase, recSalt, recIter, codec)
                }
            }
            val plaintext = decryptWithPassphraseKey(rec.ciphertextBase64, rec.ivBase64, recKey, codec)
            rec.recordId to plaintext
        }
        return RestoreWithPolicyResult(
            records = decrypted,
            needsReencryptionTo600k = needsReencryption,
            detectedIterations = header.kdfIterations
        )
    }

    fun restoreBackupRecords(
        passphrase: String,
        header: BackupHeader,
        records: List<EncryptedBackupRecord>,
        codec: Base64Codec = AndroidBase64Codec
    ): List<Pair<String, String>> = restoreBackupWithPolicy(passphrase, header, records, codec).records

    /**
     * Re-encrypts restored (domainId -> plaintext) records under a fresh >=600,000-iteration backup header.
     */
    fun upgradeRecordsToFresh600kHeader(
        passphrase: String,
        domainRecords: List<Pair<String, String>>,
        iterations: Int = MIN_NEW_BACKUP_KDF_ITERATIONS,
        codec: Base64Codec = AndroidBase64Codec
    ): Pair<BackupHeader, List<EncryptedBackupRecord>> {
        val (freshMasterKey, freshHeader) = createBackupHeader(passphrase, iterations, codec)
        val upgradedRecords = domainRecords.map { (domainId, plaintext) ->
            val env = encryptRecordWithMasterKey(plaintext, freshMasterKey, codec)
            EncryptedBackupRecord(
                recordId = hmacOpaqueId(freshMasterKey, domainId),
                ciphertextBase64 = env.ciphertextBase64,
                ivBase64 = env.ivBase64,
                legacySaltBase64 = null,
                legacyKdfIterations = null
            )
        }
        return freshHeader to upgradedRecords
    }

    fun createKeyCheckSentinel(
        key: SecretKey,
        saltBase64: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        codec: Base64Codec = AndroidBase64Codec
    ): EncryptedEnvelope {
        return encryptWithPassphraseKey(KEY_CHECK_SENTINEL, key, saltBase64, iterations, codec)
    }

    fun verifyKeyCheckSentinel(
        ciphertextBase64: String,
        ivBase64: String,
        key: SecretKey,
        codec: Base64Codec = AndroidBase64Codec
    ): Boolean {
        return try {
            decryptWithPassphraseKey(ciphertextBase64, ivBase64, key, codec) == KEY_CHECK_SENTINEL
        } catch (_: Exception) {
            false
        }
    }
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
                Log.e(TAG, "Failed wrapping initial DB key with Keystore: ${e::class.simpleName}")
                rawKey.fill(0)
                null to VaultKeyStatus.KEYSTORE_UNAVAILABLE
            }
        }

        return try {
            val unwrapped = unwrapWithKeystore(wrappedB64, ivB64)
            unwrapped to VaultKeyStatus.READY
        } catch (e: KeyPermanentlyInvalidatedException) {
            Log.e(TAG, "Keystore key permanently invalidated: ${e::class.simpleName}")
            null to VaultKeyStatus.KEYSTORE_INVALIDATED_NEEDS_RECOVERY
        } catch (e: Exception) {
            Log.e(TAG, "Failed unwrapping DB key: ${e::class.simpleName}")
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

    fun generateSaltBase64(): String = PassphraseCrypto.generateSaltBase64(AndroidBase64Codec)

    fun derivePassphraseKey(
        passphrase: String,
        saltBase64: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS
    ): SecretKey = PassphraseCrypto.derivePassphraseKey(passphrase, saltBase64, iterations, AndroidBase64Codec)

    fun hmacOpaqueId(key: SecretKey, domainIdentifier: String): String =
        PassphraseCrypto.hmacOpaqueId(key, domainIdentifier)

    fun encryptWithPassphraseKey(
        plaintext: String,
        key: SecretKey,
        saltBase64: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS
    ): EncryptedEnvelope =
        PassphraseCrypto.encryptWithPassphraseKey(plaintext, key, saltBase64, iterations, AndroidBase64Codec)

    fun decryptWithPassphraseKey(
        ciphertextBase64: String,
        ivBase64: String,
        key: SecretKey
    ): String = PassphraseCrypto.decryptWithPassphraseKey(ciphertextBase64, ivBase64, key, AndroidBase64Codec)

    fun createKeyCheckSentinel(
        key: SecretKey,
        saltBase64: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS
    ): EncryptedEnvelope =
        PassphraseCrypto.createKeyCheckSentinel(key, saltBase64, iterations, AndroidBase64Codec)

    fun verifyKeyCheckSentinel(ciphertextBase64: String, ivBase64: String, key: SecretKey): Boolean =
        PassphraseCrypto.verifyKeyCheckSentinel(ciphertextBase64, ivBase64, key, AndroidBase64Codec)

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
        const val DEFAULT_PBKDF2_ITERATIONS = PassphraseCrypto.DEFAULT_PBKDF2_ITERATIONS
    }
}
