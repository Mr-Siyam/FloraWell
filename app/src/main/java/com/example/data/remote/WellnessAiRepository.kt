package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.domain.AnonymizedWellnessSummary
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.remoteconfig.remoteConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class PersonalizedWellnessCard(
    val headline: String,
    val phaseReflection: String,
    val nutritionTip: String,
    val movementTip: String,
    val restTip: String,
    val safetyNote: String
)

object AiModelConfigProvider {
    private const val DEFAULT_PRIMARY_MODEL = "gemini-4-hydrogen"
    private const val DEFAULT_FALLBACK_MODEL = "gemini-3.5-flash-lite"

    fun initRemoteConfigDefaultsAndFetch() {
        try {
            val rc = Firebase.remoteConfig
            rc.setDefaultsAsync(
                mapOf(
                    "ai_primary_model" to DEFAULT_PRIMARY_MODEL,
                    "ai_fallback_model" to DEFAULT_FALLBACK_MODEL,
                    "feature_community_enabled" to BuildConfig.ENABLE_COMMUNITY
                )
            )
            rc.fetchAndActivate()
        } catch (e: Exception) {
            Log.w("AiModelConfigProvider", "Remote Config initialization skipped: ${e::class.simpleName}")
        }
    }

    fun isCommunityEnabled(): Boolean {
        if (!BuildConfig.ENABLE_COMMUNITY) return false
        return try {
            Firebase.remoteConfig.getBoolean("feature_community_enabled")
        } catch (_: Exception) {
            BuildConfig.ENABLE_COMMUNITY
        }
    }

    fun getPrimaryModelName(): String {
        return try {
            val remote = Firebase.remoteConfig.getString("ai_primary_model")
            if (remote.isNotBlank()) remote else DEFAULT_PRIMARY_MODEL
        } catch (_: Exception) {
            DEFAULT_PRIMARY_MODEL
        }
    }

    fun getFallbackModelName(): String {
        return try {
            val remote = Firebase.remoteConfig.getString("ai_fallback_model")
            if (remote.isNotBlank()) remote else DEFAULT_FALLBACK_MODEL
        } catch (_: Exception) {
            DEFAULT_FALLBACK_MODEL
        }
    }
}

class WellnessAiRepository {

    private val wellnessSchema = Schema.obj(
        properties = mapOf(
            "headline" to Schema.string(description = "Warm, concise 5-8 word insight headline."),
            "phaseReflection" to Schema.string(description = "2-sentence empathetic reflection on current rhythm or stage."),
            "nutritionTip" to Schema.string(description = "Practical gentle nutrition suggestion."),
            "movementTip" to Schema.string(description = "Restorative or energized movement idea."),
            "restTip" to Schema.string(description = "Sleep or nervous-system wind-down suggestion."),
            "safetyNote" to Schema.string(description = "Brief reminder that this is wellness guidance, not medical diagnosis.")
        )
    )

    private val systemPrompt = content {
        text(
            "You are a calm, evidence-informed women's wellness educator inside FloraWell. " +
                "You receive ONLY anonymized aggregate wellness metrics (never names, dates, or private notes). " +
                "Provide gentle, supportive lifestyle guidance around nutrition, movement, and sleep. " +
                "Never diagnose medical conditions, never prescribe medication, and never claim any cycle phase is a 'safe day' against pregnancy."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = wellnessSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createPrimaryModel(): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = AiModelConfigProvider.getPrimaryModelName(),
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )

    private fun createFallbackModel(): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = AiModelConfigProvider.getFallbackModelName(),
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(createPrimaryModel()) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to fallback: ${e::class.simpleName}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; failing over to fallback: ${e::class.simpleName}")
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(createFallbackModel()) }
    }

    suspend fun generatePersonalizedInsight(
        summary: AnonymizedWellnessSummary,
        onStreamingProgress: (Int) -> Unit = {}
    ): Result<PersonalizedWellnessCard> {
        val prompt = buildString {
            append("Generate personalized wellness guidance for these anonymized aggregate metrics:\n")
            append("- Life Stage: ${summary.lifeStageLabel}\n")
            append("- Current Rhythm/Week: ${summary.phaseOrWeekLabel}\n")
            summary.averageCycleDays?.let { append("- Average Cycle Length: $it days\n") }
            if (summary.topSymptomsLast14Days.isNotEmpty()) {
                append("- Recent Frequent Symptoms: ${summary.topSymptomsLast14Days.joinToString(", ")}\n")
            }
            summary.averageSleepHours?.let { append("- Average Sleep: ${"%.1f".format(it)} hrs/night\n") }
            summary.averageSteps?.let { append("- Daily Steps Average: $it\n") }
            summary.averageRestingHr?.let { append("- Average Resting HR: $it bpm\n") }
            append("- Hydration Goal Adherence: ${summary.hydrationAdherencePercent}%")
        }

        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onStreamingProgress(buffer.length)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty response."))
            }

            val obj = JSONObject(jsonString)
            Result.success(
                PersonalizedWellnessCard(
                    headline = obj.optString("headline", "Daily Rhythm Reflection"),
                    phaseReflection = obj.optString("phaseReflection", ""),
                    nutritionTip = obj.optString("nutritionTip", ""),
                    movementTip = obj.optString("movementTip", ""),
                    restTip = obj.optString("restTip", ""),
                    safetyNote = obj.optString(
                        "safetyNote",
                        "Educational wellness guidance only; consult a clinician for medical concerns."
                    )
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI insight timed out after fallback: ${e::class.simpleName}")
            Result.failure(Exception("AI insight request timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI insight generation failed: ${e::class.simpleName}")
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "WellnessAiRepo"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )
    }
}
