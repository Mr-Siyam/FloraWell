package com.example.data.remote

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

private fun sanitizeCollectionName(path: String?): String {
    if (path.isNullOrBlank()) return "unknown"
    val segments = path.trim('/').split('/').filter { it.isNotBlank() }
    if (segments.isEmpty()) return "unknown"
    // Extract collection segments (even indices: 0, 2, 4...) so document IDs / UIDs never reach logs
    val collections = segments.filterIndexed { index, _ -> index % 2 == 0 }
    return collections.lastOrNull() ?: segments.first()
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val errorCode = (rootError as? FirebaseFirestoreException)?.code?.name
        ?: rootError::class.simpleName
        ?: "UNKNOWN"
    val collection = sanitizeCollectionName(path)

    val errorInfoJson = JSONObject().apply {
        put("errorCode", errorCode)
        put("operationType", operationType.value)
        put("collection", collection)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", jsonString)
    return jsonString
}
