package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.CycleStartEntity
import com.example.data.local.HealthDao
import com.example.data.local.HealthLogEntity
import com.example.security.CryptoVault
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.crypto.SecretKey

@Serializable
data class BackupProfilePayload(
    val lifeStageName: String,
    val cycleLengthDefault: Int,
    val periodLengthDefault: Int,
    val pregnancyDueEpochDay: Long? = null,
    val hidePregnancyContent: Boolean = false
)

data class SyncSummary(
    val uploadedCount: Int,
    val restoredCount: Int,
    val syncedAtMs: Long
)

class ZeroKnowledgeSyncRepository(
    private val db: FirebaseFirestore,
    private val cryptoVault: CryptoVault,
    private val healthDao: HealthDao
) {
    constructor(context: Context, cryptoVault: CryptoVault, healthDao: HealthDao) : this(
        FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id)),
        cryptoVault,
        healthDao
    )

    private val auth = Firebase.auth
    private val json = Json { ignoreUnknownKeys = true }

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In is required for opt-in cloud backup.")

    suspend fun initializeOrVerifyBackupHeader(
        passphrase: String,
        currentProfile: BackupProfilePayload
    ): Result<Pair<SecretKey, String>> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val userDocPath = "users/$uid"
        return try {
            val doc = db.collection("users").document(uid).get().await()
            if (doc.exists()) {
                val salt = doc.getString("kdfSaltBase64")
                    ?: return Result.failure(IllegalStateException("Backup header missing KDF salt."))
                val iterations = (doc.getLong("kdfIterations") ?: CryptoVault.DEFAULT_PBKDF2_ITERATIONS.toLong()).toInt()
                val checkCipher = doc.getString("keyCheckCiphertext") ?: ""
                val checkIv = doc.getString("keyCheckIv") ?: ""
                val derivedKey = cryptoVault.derivePassphraseKey(passphrase, salt, iterations)
                if (!cryptoVault.verifyKeyCheckSentinel(checkCipher, checkIv, derivedKey)) {
                    return Result.failure(IllegalArgumentException("Recovery passphrase did not match your encrypted backup."))
                }
                Result.success(derivedKey to salt)
            } else {
                val salt = cryptoVault.generateSaltBase64()
                val derivedKey = cryptoVault.derivePassphraseKey(passphrase, salt)
                val checkEnv = cryptoVault.createKeyCheckSentinel(derivedKey, salt)
                val profileJson = json.encodeToString(BackupProfilePayload.serializer(), currentProfile)
                val profileEnv = cryptoVault.encryptWithPassphraseKey(profileJson, derivedKey, salt)

                val payload = mapOf(
                    "userId" to uid,
                    "schemaVersion" to 1L,
                    "kdfSaltBase64" to salt,
                    "kdfIterations" to CryptoVault.DEFAULT_PBKDF2_ITERATIONS.toLong(),
                    "keyCheckCiphertext" to checkEnv.ciphertextBase64,
                    "keyCheckIv" to checkEnv.ivBase64,
                    "encryptedProfileBlob" to profileEnv.ciphertextBase64,
                    "encryptedProfileIv" to profileEnv.ivBase64,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("users").document(uid).set(payload).await()
                Result.success(derivedKey to salt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userDocPath)
            Result.failure(e)
        }
    }

    /**
     * Bidirectional zero-knowledge LWW sync using clientUpdatedAtMs and deletedAtMs tombstones.
     */
    suspend fun syncBidirectional(passphrase: String, profile: BackupProfilePayload): Result<SyncSummary> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val backupsPath = "users/$uid/encrypted_backups"
        return try {
            val (key, salt) = initializeOrVerifyBackupHeader(passphrase, profile).getOrElse {
                return Result.failure(it)
            }

            var uploaded = 0
            var restored = 0

            // 1. Pull remote encrypted backups and merge LWW
            val remoteDocs = db.collection("users").document(uid)
                .collection("encrypted_backups")
                .get()
                .await()

            for (doc in remoteDocs.documents) {
                val recordType = doc.getString("recordType") ?: continue
                val ciphertext = doc.getString("ciphertext") ?: continue
                val iv = doc.getString("iv") ?: continue
                val remoteUpdated = doc.getLong("clientUpdatedAtMs") ?: 0L
                val remoteDeleted = doc.getLong("deletedAtMs")

                val plaintext = try {
                    cryptoVault.decryptWithPassphraseKey(ciphertext, iv, key)
                } catch (_: Exception) {
                    continue
                }

                when (recordType) {
                    "HEALTH_LOG" -> {
                        val remoteLog = json.decodeFromString(HealthLogEntity.serializer(), plaintext)
                        val local = healthDao.getLogByDateIncludingDeleted(remoteLog.dateKey)
                        if (local == null || remoteUpdated > local.updatedAt) {
                            healthDao.upsertLog(
                                remoteLog.copy(
                                    updatedAt = remoteUpdated,
                                    deletedAt = remoteDeleted,
                                    syncDirty = false
                                )
                            )
                            restored++
                        }
                    }
                    "CYCLE_RECORD" -> {
                        val remoteCycle = json.decodeFromString(CycleStartEntity.serializer(), plaintext)
                        val local = healthDao.getCycleStartById(remoteCycle.id)
                        if (local == null || remoteUpdated > local.updatedAt) {
                            healthDao.upsertCycleStart(
                                remoteCycle.copy(
                                    updatedAt = remoteUpdated,
                                    deletedAt = remoteDeleted,
                                    syncDirty = false
                                )
                            )
                            restored++
                        }
                    }
                }
            }

            // 2. Push dirty local logs encrypted client-side
            val dirtyLogs = healthDao.getDirtyLogs()
            for (log in dirtyLogs) {
                val docId = "log_${log.dateKey.replace("-", "_")}"
                val encoded = json.encodeToString(HealthLogEntity.serializer(), log)
                val envelope = cryptoVault.encryptWithPassphraseKey(encoded, key, salt)
                val docRef = db.collection("users").document(uid)
                    .collection("encrypted_backups").document(docId)
                val existingRemote = docRef.get().await()
                val writeMap = mutableMapOf<String, Any>(
                    "recordType" to "HEALTH_LOG",
                    "ciphertext" to envelope.ciphertextBase64,
                    "iv" to envelope.ivBase64,
                    "salt" to envelope.saltBase64,
                    "kdfIterations" to envelope.kdfIterations.toLong(),
                    "clientUpdatedAtMs" to log.updatedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (log.deletedAt != null) {
                    writeMap["deletedAtMs"] = log.deletedAt
                }
                if (existingRemote.exists()) {
                    docRef.update(writeMap.filterKeys { it != "recordType" }).await()
                } else {
                    writeMap["createdAt"] = FieldValue.serverTimestamp()
                    docRef.set(writeMap).await()
                }
                healthDao.markLogSynced(log.dateKey, log.updatedAt)
                uploaded++
            }

            val dirtyCycles = healthDao.getDirtyCycleStarts()
            for (cycle in dirtyCycles) {
                val docId = "cycle_${cycle.id}"
                val encoded = json.encodeToString(CycleStartEntity.serializer(), cycle)
                val envelope = cryptoVault.encryptWithPassphraseKey(encoded, key, salt)
                val docRef = db.collection("users").document(uid)
                    .collection("encrypted_backups").document(docId)
                val existingRemote = docRef.get().await()
                val writeMap = mutableMapOf<String, Any>(
                    "recordType" to "CYCLE_RECORD",
                    "ciphertext" to envelope.ciphertextBase64,
                    "iv" to envelope.ivBase64,
                    "salt" to envelope.saltBase64,
                    "kdfIterations" to envelope.kdfIterations.toLong(),
                    "clientUpdatedAtMs" to cycle.updatedAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cycle.deletedAt != null) {
                    writeMap["deletedAtMs"] = cycle.deletedAt
                }
                if (existingRemote.exists()) {
                    docRef.update(writeMap.filterKeys { it != "recordType" }).await()
                } else {
                    writeMap["createdAt"] = FieldValue.serverTimestamp()
                    docRef.set(writeMap).await()
                }
                healthDao.markCycleSynced(cycle.id, cycle.updatedAt)
                uploaded++
            }

            Result.success(SyncSummary(uploaded, restored, System.currentTimeMillis()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, backupsPath)
            Result.failure(e)
        }
    }

    /**
     * Deletes all user-owned encrypted backups, community authorship records, and account doc.
     */
    suspend fun deleteAllCloudUserData(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val userPath = "users/$uid"
        return try {
            val subcollections = listOf("encrypted_backups", "community_authored", "blocked_tokens", "community_meta")
            for (sub in subcollections) {
                val snap = db.collection("users").document(uid).collection(sub).get().await()
                for (doc in snap.documents) {
                    doc.reference.delete().await()
                }
            }
            db.collection("users").document(uid).delete().await()
            try {
                auth.currentUser?.delete()?.await()
            } catch (_: Exception) {
                // Re-authentication may be required for Auth deletion if session is stale; Firestore data is purged.
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, userPath)
            Result.failure(e)
        }
    }
}
