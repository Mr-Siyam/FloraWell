package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.AppointmentEntity
import com.example.data.local.CycleStartEntity
import com.example.data.local.HealthDao
import com.example.data.local.HealthLogEntity
import com.example.data.local.WearableMetricEntity
import com.example.security.CryptoVault
import com.example.security.PassphraseCrypto
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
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
    val syncedAtMs: Long,
    val restoredProfile: BackupProfilePayload? = null,
    val upgradedKdfFromLegacy: Boolean = false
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

    private data class BackupHeaderSession(
        val key: SecretKey,
        val salt: String,
        val iterations: Int,
        val restoredProfile: BackupProfilePayload?,
        val needsKdfUpgrade: Boolean
    )

    private suspend fun initializeOrVerifyBackupHeader(
        passphrase: String,
        currentProfile: BackupProfilePayload
    ): Result<BackupHeaderSession> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val userDocPath = "users/$uid"
        return try {
            val doc = db.collection("users").document(uid).get().await()
            if (doc.exists()) {
                val salt = doc.getString("kdfSaltBase64")
                    ?: return Result.failure(IllegalStateException("Backup header missing KDF salt."))
                val rawIterations = doc.getLong("kdfIterations")?.toInt()
                    ?: return Result.failure(
                        PassphraseCrypto.KdfTamperingException(
                            "Warning: Backup header is missing KDF iteration metadata (possible tampering). Restore aborted."
                        )
                    )
                val kdfStatus = PassphraseCrypto.classifyIterationsForRead(rawIterations)
                if (kdfStatus == PassphraseCrypto.KdfHeaderStatus.REJECT_SUSPECTED_TAMPER) {
                    return Result.failure(
                        PassphraseCrypto.KdfTamperingException(
                            "Warning: Backup header uses an unrecognized or downgraded KDF count ($rawIterations; possible tampering). Restore aborted."
                        )
                    )
                }
                val checkCipher = doc.getString("keyCheckCiphertext") ?: ""
                val checkIv = doc.getString("keyCheckIv") ?: ""
                val derivedKey = cryptoVault.derivePassphraseKey(passphrase, salt, rawIterations)
                if (!cryptoVault.verifyKeyCheckSentinel(checkCipher, checkIv, derivedKey)) {
                    return Result.failure(IllegalArgumentException("Recovery passphrase did not match your encrypted backup."))
                }
                val profileCipher = doc.getString("encryptedProfileBlob")
                val profileIv = doc.getString("encryptedProfileIv")
                val restoredProfile = if (!profileCipher.isNullOrBlank() && !profileIv.isNullOrBlank()) {
                    val profileJson = cryptoVault.decryptWithPassphraseKey(profileCipher, profileIv, derivedKey)
                    json.decodeFromString(BackupProfilePayload.serializer(), profileJson)
                } else null
                Result.success(
                    BackupHeaderSession(
                        key = derivedKey,
                        salt = salt,
                        iterations = rawIterations,
                        restoredProfile = restoredProfile,
                        needsKdfUpgrade = kdfStatus == PassphraseCrypto.KdfHeaderStatus.LEGACY_NEEDS_REENCRYPT
                    )
                )
            } else {
                val iterations = CryptoVault.DEFAULT_PBKDF2_ITERATIONS
                PassphraseCrypto.validateHeaderIterationsForWrite(iterations)
                val salt = cryptoVault.generateSaltBase64()
                val derivedKey = cryptoVault.derivePassphraseKey(passphrase, salt, iterations)
                val checkEnv = cryptoVault.createKeyCheckSentinel(derivedKey, salt, iterations)
                val profileJson = json.encodeToString(BackupProfilePayload.serializer(), currentProfile)
                val profileEnv = cryptoVault.encryptWithPassphraseKey(profileJson, derivedKey, salt, iterations)

                val payload = mapOf(
                    "userId" to uid,
                    "schemaVersion" to 1L,
                    "kdfSaltBase64" to salt,
                    "kdfIterations" to iterations.toLong(),
                    "keyCheckCiphertext" to checkEnv.ciphertextBase64,
                    "keyCheckIv" to checkEnv.ivBase64,
                    "encryptedProfileBlob" to profileEnv.ciphertextBase64,
                    "encryptedProfileIv" to profileEnv.ivBase64,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("users").document(uid).set(payload).await()
                Result.success(BackupHeaderSession(derivedKey, salt, iterations, null, needsKdfUpgrade = false))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PassphraseCrypto.KdfTamperingException) {
            Result.failure(e)
        } catch (e: GeneralSecurityException) {
            Result.failure(IllegalStateException("Encrypted backup profile integrity verification failed.", e))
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
            val session = initializeOrVerifyBackupHeader(passphrase, profile).getOrElse {
                return Result.failure(it)
            }
            var key = session.key
            var salt = session.salt
            var iterations = session.iterations
            val keyCache = mutableMapOf("$salt:$iterations" to key)
            var anyLegacyRecord = false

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
                val docSalt = doc.getString("salt")?.takeIf { it.isNotBlank() }
                val explicitDocIter = doc.getLong("kdfIterations")?.toInt()
                if (explicitDocIter != null) {
                    val recStatus = PassphraseCrypto.classifyIterationsForRead(explicitDocIter)
                    if (recStatus == PassphraseCrypto.KdfHeaderStatus.REJECT_SUSPECTED_TAMPER) {
                        return Result.failure(
                            PassphraseCrypto.KdfTamperingException(
                                "Warning: Remote record uses an unrecognized KDF count ($explicitDocIter; possible tampering). Restore aborted."
                            )
                        )
                    }
                    if (recStatus == PassphraseCrypto.KdfHeaderStatus.LEGACY_NEEDS_REENCRYPT) {
                        anyLegacyRecord = true
                    }
                }
                if (docSalt != null) {
                    anyLegacyRecord = true
                }
                val docIter = explicitDocIter ?: iterations
                val remoteUpdated = doc.getLong("clientUpdatedAtMs") ?: 0L
                val remoteDeleted = doc.getLong("deletedAtMs")

                val docKey = if (docSalt == null || (docSalt == salt && docIter == iterations)) {
                    key
                } else {
                    keyCache.getOrPut("$docSalt:$docIter") {
                        cryptoVault.derivePassphraseKey(passphrase, docSalt, docIter)
                    }
                }

                // Do NOT swallow GeneralSecurityException (AEADBadTagException) so tampering surfaces loudly
                val plaintext = try {
                    cryptoVault.decryptWithPassphraseKey(ciphertext, iv, docKey)
                } catch (e: GeneralSecurityException) {
                    return Result.failure(
                        IllegalStateException(
                            "Encrypted backup integrity check failed for a remote record; data may be tampered or corrupted.",
                            e
                        )
                    )
                }

                when (recordType) {
                    "HEALTH_LOG" -> {
                        val remoteLog = json.decodeFromString(HealthLogEntity.serializer(), plaintext)
                        val local = healthDao.getLogByDateIncludingDeleted(remoteLog.dateKey)
                        val resolution = SyncConflictResolver.resolvePull(
                            localUpdatedAtMs = local?.updatedAt,
                            localDeletedAtMs = local?.deletedAt,
                            remoteUpdatedAtMs = remoteUpdated,
                            remoteDeletedAtMs = remoteDeleted
                        )
                        if (resolution != SyncConflictResolver.PullResolution.KEEP_LOCAL) {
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
                        val resolution = SyncConflictResolver.resolvePull(
                            localUpdatedAtMs = local?.updatedAt,
                            localDeletedAtMs = local?.deletedAt,
                            remoteUpdatedAtMs = remoteUpdated,
                            remoteDeletedAtMs = remoteDeleted
                        )
                        if (resolution != SyncConflictResolver.PullResolution.KEEP_LOCAL) {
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
                    "WEARABLE_METRIC" -> {
                        val remoteWearable = json.decodeFromString(WearableMetricEntity.serializer(), plaintext)
                        val local = healthDao.getWearableByDateIncludingDeleted(remoteWearable.dateKey)
                        val resolution = SyncConflictResolver.resolvePull(
                            localUpdatedAtMs = local?.updatedAt,
                            localDeletedAtMs = local?.deletedAt,
                            remoteUpdatedAtMs = remoteUpdated,
                            remoteDeletedAtMs = remoteDeleted
                        )
                        if (resolution != SyncConflictResolver.PullResolution.KEEP_LOCAL) {
                            healthDao.upsertWearableMetrics(
                                listOf(
                                    remoteWearable.copy(
                                        updatedAt = remoteUpdated,
                                        deletedAt = remoteDeleted,
                                        syncDirty = false
                                    )
                                )
                            )
                            restored++
                        }
                    }
                    "APPOINTMENT" -> {
                        val remoteAppt = json.decodeFromString(AppointmentEntity.serializer(), plaintext)
                        val local = healthDao.getAppointmentById(remoteAppt.id)
                        val resolution = SyncConflictResolver.resolvePull(
                            localUpdatedAtMs = local?.updatedAt,
                            localDeletedAtMs = local?.deletedAt,
                            remoteUpdatedAtMs = remoteUpdated,
                            remoteDeletedAtMs = remoteDeleted
                        )
                        if (resolution != SyncConflictResolver.PullResolution.KEEP_LOCAL) {
                            healthDao.upsertAppointment(
                                remoteAppt.copy(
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

            // 2. If backup was read from legacy 100k/310k KDF header or per-doc salts, rotate to a fresh 600k header
            val shouldUpgradeTo600k = session.needsKdfUpgrade || anyLegacyRecord
            val legacyRemoteDocRefs = if (shouldUpgradeTo600k) remoteDocs.documents.map { it.reference } else emptyList()
            val upgradedDocIds = mutableSetOf<String>()

            if (shouldUpgradeTo600k) {
                val freshIterations = PassphraseCrypto.MIN_NEW_BACKUP_KDF_ITERATIONS
                PassphraseCrypto.validateHeaderIterationsForWrite(freshIterations)
                val freshSalt = cryptoVault.generateSaltBase64()
                val freshKey = cryptoVault.derivePassphraseKey(passphrase, freshSalt, freshIterations)
                val freshCheckEnv = cryptoVault.createKeyCheckSentinel(freshKey, freshSalt, freshIterations)
                val profileJson = json.encodeToString(BackupProfilePayload.serializer(), profile)
                val freshProfileEnv = cryptoVault.encryptWithPassphraseKey(profileJson, freshKey, freshSalt, freshIterations)

                db.collection("users").document(uid).update(
                    mapOf(
                        "kdfSaltBase64" to freshSalt,
                        "kdfIterations" to freshIterations.toLong(),
                        "keyCheckCiphertext" to freshCheckEnv.ciphertextBase64,
                        "keyCheckIv" to freshCheckEnv.ivBase64,
                        "encryptedProfileBlob" to freshProfileEnv.ciphertextBase64,
                        "encryptedProfileIv" to freshProfileEnv.ivBase64,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                key = freshKey
                salt = freshSalt
                iterations = freshIterations
                healthDao.markAllDirtyForFreshBackup()
            }

            // 3. Push dirty local records using opaque HMAC docIds & transactional LWW checks
            for (log in healthDao.getDirtyLogs()) {
                val docId = cryptoVault.hmacOpaqueId(key, "HEALTH_LOG:${log.dateKey}")
                upgradedDocIds.add(docId)
                val encoded = json.encodeToString(HealthLogEntity.serializer(), log)
                if (pushEncryptedRecordTransactional(uid, docId, "HEALTH_LOG", encoded, log.updatedAt, log.deletedAt, key, salt, iterations)) {
                    uploaded++
                }
                healthDao.markLogSynced(log.dateKey, log.updatedAt)
            }

            for (cycle in healthDao.getDirtyCycleStarts()) {
                val docId = cryptoVault.hmacOpaqueId(key, "CYCLE_RECORD:${cycle.id}")
                upgradedDocIds.add(docId)
                val encoded = json.encodeToString(CycleStartEntity.serializer(), cycle)
                if (pushEncryptedRecordTransactional(uid, docId, "CYCLE_RECORD", encoded, cycle.updatedAt, cycle.deletedAt, key, salt, iterations)) {
                    uploaded++
                }
                healthDao.markCycleSynced(cycle.id, cycle.updatedAt)
            }

            for (wearable in healthDao.getDirtyWearables()) {
                val docId = cryptoVault.hmacOpaqueId(key, "WEARABLE_METRIC:${wearable.dateKey}")
                upgradedDocIds.add(docId)
                val encoded = json.encodeToString(WearableMetricEntity.serializer(), wearable)
                if (pushEncryptedRecordTransactional(uid, docId, "WEARABLE_METRIC", encoded, wearable.updatedAt, wearable.deletedAt, key, salt, iterations)) {
                    uploaded++
                }
                healthDao.markWearableSynced(wearable.dateKey, wearable.updatedAt)
            }

            for (appt in healthDao.getDirtyAppointments()) {
                val docId = cryptoVault.hmacOpaqueId(key, "APPOINTMENT:${appt.id}")
                upgradedDocIds.add(docId)
                val encoded = json.encodeToString(AppointmentEntity.serializer(), appt)
                if (pushEncryptedRecordTransactional(uid, docId, "APPOINTMENT", encoded, appt.updatedAt, appt.deletedAt, key, salt, iterations)) {
                    uploaded++
                }
                healthDao.markAppointmentSynced(appt.id, appt.updatedAt)
            }

            if (shouldUpgradeTo600k) {
                val staleRefs = legacyRemoteDocRefs.filter { it.id !in upgradedDocIds }
                staleRefs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { ref -> batch.delete(ref) }
                    batch.commit().await()
                }
            } else {
                // Refresh encrypted profile snapshot
                val profileJson = json.encodeToString(BackupProfilePayload.serializer(), profile)
                val profileEnv = cryptoVault.encryptWithPassphraseKey(profileJson, key, salt, iterations)
                db.collection("users").document(uid).update(
                    mapOf(
                        "encryptedProfileBlob" to profileEnv.ciphertextBase64,
                        "encryptedProfileIv" to profileEnv.ivBase64,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(SyncSummary(uploaded, restored, System.currentTimeMillis(), session.restoredProfile, shouldUpgradeTo600k))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, backupsPath)
            Result.failure(e)
        }
    }

    private suspend fun pushEncryptedRecordTransactional(
        uid: String,
        docId: String,
        recordType: String,
        plaintextJson: String,
        clientUpdatedAtMs: Long,
        deletedAtMs: Long?,
        key: SecretKey,
        salt: String,
        iterations: Int
    ): Boolean {
        val clampedUpdated = SyncConflictResolver.clampFutureTimestamp(
            clientUpdatedAtMs,
            System.currentTimeMillis()
        ).effectiveTimestampMs
        val envelope = cryptoVault.encryptWithPassphraseKey(plaintextJson, key, "", iterations)
        val docRef = db.collection("users").document(uid)
            .collection("encrypted_backups").document(docId)

        return db.runTransaction { tx ->
            val snap = tx.get(docRef)
            val remoteUpdated = snap.getLong("clientUpdatedAtMs")
            val remoteDeleted = snap.getLong("deletedAtMs")
            val decision = SyncConflictResolver.resolvePush(
                localUpdatedAtMs = clampedUpdated,
                localDeletedAtMs = deletedAtMs,
                remoteExists = snap.exists(),
                remoteUpdatedAtMs = remoteUpdated,
                remoteDeletedAtMs = remoteDeleted
            )
            if (decision == SyncConflictResolver.PushResolution.SKIP_REMOTE_NEWER) {
                return@runTransaction false
            }
            val writeMap = mutableMapOf<String, Any>(
                "recordType" to recordType,
                "ciphertext" to envelope.ciphertextBase64,
                "iv" to envelope.ivBase64,
                "clientUpdatedAtMs" to clampedUpdated,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (deletedAtMs != null) {
                writeMap["deletedAtMs"] = deletedAtMs
            }
            if (snap.exists()) {
                tx.update(docRef, writeMap.filterKeys { it != "recordType" })
            } else {
                writeMap["createdAt"] = FieldValue.serverTimestamp()
                tx.set(docRef, writeMap)
            }
            true
        }.await()
    }

    /**
     * Deletes ONLY cloud backup header & encrypted_backups subcollection so the user can configure
     * a brand-new recovery passphrase after losing the old one, while keeping local SQLCipher data.
     */
    suspend fun resetCloudBackupOnly(): Result<Unit> {
        val currentUser = auth.currentUser ?: return Result.failure(IllegalStateException("Google Sign-In required to reset cloud backup."))
        val uid = currentUser.uid
        val userPath = "users/$uid"
        return try {
            val refsToDelete = mutableListOf<DocumentReference>()
            val backupsSnap = db.collection("users").document(uid)
                .collection("encrypted_backups")
                .get()
                .await()
            backupsSnap.documents.forEach { refsToDelete.add(it.reference) }
            refsToDelete.add(db.collection("users").document(uid))

            refsToDelete.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, userPath)
            Result.failure(e)
        }
    }

    /**
     * Deletes user's public community posts and replies first (via private community_authored refs),
     * batch-deletes all user-owned Firestore subcollections and user profile doc,
     * and deletes the Firebase Auth account (propagating re-auth errors if required).
     */
    suspend fun deleteAllCloudUserData(): Result<Unit> {
        val currentUser = auth.currentUser ?: return Result.success(Unit)
        val uid = currentUser.uid
        val userPath = "users/$uid"
        return try {
            val publicRefsToDelete = mutableListOf<DocumentReference>()
            val privateRefsToDelete = mutableListOf<DocumentReference>()

            // Collect authored public posts & replies BEFORE deleting community_authored proofs
            val authoredSnap = db.collection("users").document(uid)
                .collection("community_authored")
                .get()
                .await()
            for (doc in authoredSnap.documents) {
                val targetType = doc.getString("targetType")
                val targetId = doc.getString("targetId") ?: doc.id
                if (targetType == "POST") {
                    publicRefsToDelete.add(db.collection("community_posts").document(targetId))
                } else if (targetType == "REPLY") {
                    val parentPostId = doc.getString("postId")
                    if (!parentPostId.isNullOrBlank()) {
                        publicRefsToDelete.add(
                            db.collection("community_posts").document(parentPostId)
                                .collection("replies").document(targetId)
                        )
                    }
                }
                privateRefsToDelete.add(doc.reference)
            }

            val subcollections = listOf("encrypted_backups", "blocked_tokens")
            for (sub in subcollections) {
                val snap = db.collection("users").document(uid).collection(sub).get().await()
                snap.documents.forEach { privateRefsToDelete.add(it.reference) }
            }
            privateRefsToDelete.add(db.collection("users").document(uid))

            // Delete public content while ownership proofs still exist, then delete private ownership docs
            (publicRefsToDelete + privateRefsToDelete).chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }

            // Delete Firebase Auth account — surface errors (e.g. FirebaseAuthRecentLoginRequiredException)
            currentUser.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, userPath)
            Result.failure(e)
        }
    }
}
