package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.domain.DeterministicRedFlagEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.UUID

enum class CommunityTopic(val label: String) {
    ALL("All Topics"),
    CYCLE("Cycle & Hormones"),
    PREGNANCY("Pregnancy"),
    NUTRITION("Nutrition & Sleep"),
    WELLNESS("Mental Wellness"),
    POSTPARTUM("Postpartum & Recovery")
}

@Keep
@IgnoreExtraProperties
data class CommunityPost(
    val id: String = "",
    val postToken: String = "",
    val postAlias: String = "",
    val avatarHueIndex: Long = 0L,
    val topic: String = "CYCLE",
    val title: String = "",
    val body: String = "",
    val supportCount: Long = 0L,
    val replyCount: Long = 0L,
    val reportCount: Long = 0L,
    val hiddenByModeration: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): CommunityPost {
            return CommunityPost(
                id = doc.id,
                postToken = doc.getString("postToken") ?: "",
                postAlias = doc.getString("postAlias") ?: "Anonymous Botanical",
                avatarHueIndex = (doc.get("avatarHueIndex") as? Number)?.toLong() ?: 0L,
                topic = doc.getString("topic") ?: "CYCLE",
                title = doc.getString("title") ?: "",
                body = doc.getString("body") ?: "",
                supportCount = (doc.get("supportCount") as? Number)?.toLong() ?: 0L,
                replyCount = (doc.get("replyCount") as? Number)?.toLong() ?: 0L,
                reportCount = (doc.get("reportCount") as? Number)?.toLong() ?: 0L,
                hiddenByModeration = doc.getBoolean("hiddenByModeration") ?: false,
                createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CommunityReply(
    val id: String = "",
    val replyToken: String = "",
    val replyAlias: String = "",
    val body: String = "",
    val hiddenByModeration: Boolean = false,
    val createdAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): CommunityReply {
            return CommunityReply(
                id = doc.id,
                replyToken = doc.getString("replyToken") ?: "",
                replyAlias = doc.getString("replyAlias") ?: "Anonymous Botanical",
                body = doc.getString("body") ?: "",
                hiddenByModeration = doc.getBoolean("hiddenByModeration") ?: false,
                createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            )
        }
    }
}

data class CommunityPageResult(
    val posts: List<CommunityPost>,
    val lastSnapshot: DocumentSnapshot?,
    val hasMore: Boolean
)

class CommunityRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id))
    )

    private val auth = Firebase.auth
    private val secureRandom = SecureRandom()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In required to participate in Community.")

    fun generatePerPostAlias(): Pair<String, String> {
        val adjectives = listOf("Calm", "Warm", "Gentle", "Quiet", "Kind", "Soft", "Serene", "Bright")
        val botanicals = listOf("Willow", "Sage", "Camellia", "Olive", "Clover", "Lotus", "Fern", "Chamomile")
        val adj = adjectives[secureRandom.nextInt(adjectives.size)]
        val plant = botanicals[secureRandom.nextInt(botanicals.size)]
        val code = "%04X".format(secureRandom.nextInt(0x10000))
        val token = "tok_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        return "$adj $plant #$code" to token
    }

    /**
     * Observes only the active 20-item visible window (aligned 1:1 with allow list hiddenByModeration == false).
     */
    fun observeFirstPagePosts(): Flow<List<CommunityPost>> = flow {
        requireUserId()
        val path = "community_posts"
        emitAll(
            db.collection("community_posts")
                .whereEqualTo("hiddenByModeration", false)
                .limit(PAGE_SIZE.toLong())
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .map { CommunityPost.fromSnapshot(it) }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun loadNextPage(lastDoc: DocumentSnapshot?): Result<CommunityPageResult> {
        return try {
            requireUserId()
            var query = db.collection("community_posts")
                .whereEqualTo("hiddenByModeration", false)
                .limit(PAGE_SIZE.toLong())
            if (lastDoc != null) {
                query = query.startAfter(lastDoc)
            }
            val snap = query.get().await()
            val posts = snap.documents
                .map { CommunityPost.fromSnapshot(it) }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
            Result.success(
                CommunityPageResult(
                    posts = posts,
                    lastSnapshot = snap.documents.lastOrNull(),
                    hasMore = snap.documents.size >= PAGE_SIZE
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "community_posts")
            Result.failure(e)
        }
    }

    fun observeBlockedTokens(): Flow<Set<String>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/blocked_tokens"
        emitAll(
            db.collection("users").document(uid).collection("blocked_tokens")
                .snapshots()
                .map { snap -> snap.documents.mapNotNull { it.getString("postToken") }.toSet() }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMyAuthoredIds(): Flow<Set<String>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/community_authored"
        emitAll(
            db.collection("users").document(uid).collection("community_authored")
                .snapshots()
                .map { snap -> snap.documents.map { it.id }.toSet() }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeReplies(postId: String): Flow<List<CommunityReply>> = flow {
        requireUserId()
        val path = "community_posts/$postId/replies"
        emitAll(
            db.collection("community_posts").document(postId).collection("replies")
                .whereEqualTo("hiddenByModeration", false)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .map { CommunityReply.fromSnapshot(it) }
                        .sortedBy { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser != null) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createAnonymousPost(
        topic: CommunityTopic,
        title: String,
        body: String,
        countryCode: String = java.util.Locale.getDefault().country
    ): Result<String> {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.length !in 4..140) {
            return Result.failure(IllegalArgumentException("Title must be 4 to 140 characters."))
        }
        if (cleanBody.length !in 10..2000) {
            return Result.failure(IllegalArgumentException("Post body must be 10 to 2000 characters."))
        }
        val scan = DeterministicRedFlagEngine.scanCommunityText(cleanTitle, cleanBody, countryCode)
        if (scan.blockedReason != null) {
            return Result.failure(CommunitySafetyException(scan.blockedForCrisis, scan.blockedReason))
        }

        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val postId = "post_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val (alias, token) = generatePerPostAlias()
        val topicKey = if (topic == CommunityTopic.ALL) "CYCLE" else topic.name
        val hueIdx = secureRandom.nextInt(8).toLong()

        return try {
            val batch = db.batch()
            val postRef = db.collection("community_posts").document(postId)
            val authoredRef = db.collection("users").document(uid).collection("community_authored").document(postId)
            val rateRef = db.collection("users").document(uid).collection("community_meta").document("rate_limit")

            batch.set(
                postRef,
                mapOf(
                    "postToken" to token,
                    "postAlias" to alias,
                    "avatarHueIndex" to hueIdx,
                    "topic" to topicKey,
                    "title" to cleanTitle,
                    "body" to cleanBody,
                    "supportCount" to 0L,
                    "replyCount" to 0L,
                    "reportCount" to 0L,
                    "hiddenByModeration" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                authoredRef,
                mapOf(
                    "targetId" to postId,
                    "targetType" to "POST",
                    "postToken" to token,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(rateRef, mapOf("lastPostAt" to FieldValue.serverTimestamp()))
            batch.commit().await()
            Result.success(alias)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "community_posts/$postId")
            Result.failure(e)
        }
    }

    suspend fun addAnonymousReply(
        postId: String,
        body: String,
        countryCode: String = java.util.Locale.getDefault().country
    ): Result<Unit> {
        val cleanBody = body.trim()
        if (cleanBody.length !in 2..1000) {
            return Result.failure(IllegalArgumentException("Reply must be 2 to 1000 characters."))
        }
        val scan = DeterministicRedFlagEngine.scanCommunityText("", cleanBody, countryCode)
        if (scan.blockedReason != null) {
            return Result.failure(CommunitySafetyException(scan.blockedForCrisis, scan.blockedReason))
        }

        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val replyId = "rep_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val (alias, token) = generatePerPostAlias()

        return try {
            val batch = db.batch()
            val replyRef = db.collection("community_posts").document(postId).collection("replies").document(replyId)
            val authoredRef = db.collection("users").document(uid).collection("community_authored").document(replyId)
            val rateRef = db.collection("users").document(uid).collection("community_meta").document("rate_limit")
            val postRef = db.collection("community_posts").document(postId)

            batch.set(
                replyRef,
                mapOf(
                    "replyToken" to token,
                    "replyAlias" to alias,
                    "body" to cleanBody,
                    "hiddenByModeration" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                authoredRef,
                mapOf(
                    "targetId" to replyId,
                    "targetType" to "REPLY",
                    "postId" to postId,
                    "postToken" to token,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(rateRef, mapOf("lastPostAt" to FieldValue.serverTimestamp()))
            batch.update(
                postRef,
                mapOf(
                    "replyCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "community_posts/$postId/replies/$replyId")
            Result.failure(e)
        }
    }

    suspend fun supportPost(postId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val batch = db.batch()
            val postRef = db.collection("community_posts").document(postId)
            val supportRef = postRef.collection("supports").document(uid)
            batch.set(supportRef, mapOf("createdAt" to FieldValue.serverTimestamp()))
            batch.update(
                postRef,
                mapOf(
                    "supportCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "community_posts/$postId")
            Result.failure(e)
        }
    }

    suspend fun deleteMyPost(postId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            db.collection("community_posts").document(postId).delete().await()
            db.collection("users").document(uid).collection("community_authored").document(postId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "community_posts/$postId")
            Result.failure(e)
        }
    }

    suspend fun blockPostToken(postToken: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val safeDocId = postToken.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(64)
        return try {
            db.collection("users").document(uid).collection("blocked_tokens").document(safeDocId)
                .set(
                    mapOf(
                        "postToken" to postToken,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/blocked_tokens/$safeDocId")
            Result.failure(e)
        }
    }

    suspend fun reportPost(
        post: CommunityPost,
        reason: String,
        details: String
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val reportId = "rpt_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        return try {
            val batch = db.batch()
            val reportRef = db.collection("moderation_reports").document(reportId)
            val postRef = db.collection("community_posts").document(post.id)
            val postReporterRef = postRef.collection("reports").document(uid)
            batch.set(
                reportRef,
                mapOf(
                    "reporterUid" to uid,
                    "targetType" to "POST",
                    "targetId" to post.id,
                    "reason" to reason,
                    "details" to details.take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(postReporterRef, mapOf("createdAt" to FieldValue.serverTimestamp()))
            val newReportCount = post.reportCount + 1L
            val postUpdate = mutableMapOf<String, Any>(
                "reportCount" to newReportCount,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newReportCount >= 3L) {
                postUpdate["hiddenByModeration"] = true
            }
            batch.update(postRef, postUpdate)
            batch.commit().await()
            // Also locally hide via blocked token for immediate reporter relief
            blockPostToken(post.postToken)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "moderation_reports/$reportId")
            Result.failure(e)
        }
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}

class CommunitySafetyException(
    val isCrisis: Boolean,
    override val message: String
) : Exception(message)
