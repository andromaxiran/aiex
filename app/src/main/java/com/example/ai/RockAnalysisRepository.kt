package com.example.ai

import android.graphics.Bitmap
import android.util.Log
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "RockAnalysisService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class RockCandidateSummary(
    val nameFa: String,
    val category: String,
    val confidencePercent: Int,
    val reason: String
)

data class RockAnalysisResult(
    val rockNameFa: String,
    val rockNameEn: String,
    val category: String,
    val confidencePercent: Int,
    val textureAndGrain: String,
    val dominantMinerals: List<String>,
    val colorHex: Long,
    val engineeringNotes: String,
    val fieldVerificationTips: String,
    val isOfflineResult: Boolean = false,
    val visionMetricsSummary: String = "",
    val alternatives: List<RockCandidateSummary> = emptyList()
)

sealed interface RockAnalysisUiState {
    data object Idle : RockAnalysisUiState
    data object Loading : RockAnalysisUiState
    data class Success(val result: RockAnalysisResult) : RockAnalysisUiState
    data class Error(val message: String, val isOffline: Boolean = false) : RockAnalysisUiState
}

class RockAnalysisService {

    private val rockAnalysisSchema = Schema.obj(
        properties = mapOf(
            "rockNameFa" to Schema.string(description = "نام فارسی نوع سنگ یا کانی شناسایی‌شده"),
            "rockNameEn" to Schema.string(description = "نام علمی انگلیسی سنگ یا کانی"),
            "category" to Schema.enumeration(
                values = listOf("آذرین", "رسوبی", "دگرگونی", "کانی یا رگه معدنی", "نامشخص"),
                description = "رده زمین‌شناسی اصلی نمونه"
            ),
            "confidencePercent" to Schema.integer(description = "درصد اطمینان تخمینی بین 0 تا 100"),
            "textureAndGrain" to Schema.string(description = "توصیف بافت و اندازه دانه‌ها به فارسی"),
            "dominantMinerals" to Schema.array(
                items = Schema.string(),
                description = "فهرست کانی‌های شاخص قابل مشاهده به فارسی"
            ),
            "suggestedColorHex" to Schema.string(description = "کد رنگ هگز 6 رقمی مثل #78909C مناسب رنگ سنگ"),
            "engineeringNotes" to Schema.string(description = "تحلیل زمین‌شناسی و ویژگی‌های مهندسی سنگ به فارسی"),
            "fieldVerificationTips" to Schema.string(description = "پیشنهاد آزمایش صحرایی (مانند تست سختی یا اسید HCl) برای تأیید")
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = rockAnalysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildConfig(level),
            systemInstruction = content {
                text(
                    "شما یک زمین‌شناس و مهندس معدن متخصص در سنگ‌شناسی صحرایی (Petrology) هستید. " +
                        "تصویر سنگ یا رخنمون را با دقت از نظر رنگ، بافت، بلورها، لایه‌بندی، حفره‌ها، رگچه‌ها و دگرسانی تحلیل کنید " +
                        "و دقیقاً مطابق اسکیمای JSON پاسخ کوتاه، علمی و کاربردی به زبان فارسی ارائه دهید."
                )
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun identifyRock(
        bitmap: Bitmap,
        fieldNotes: String,
        fieldClues: RockFieldClues = RockFieldClues()
    ): RockAnalysisResult {
        val clueSummary = fieldClues.toPromptSummary()
        val promptText = buildString {
            append("لطفاً نوع سنگ یا نمونه معدنی موجود در این تصویر را شناسایی و تحلیل کنید.")
            if (clueSummary.isNotBlank()) {
                append("\nآزمایش‌ها و نشانه‌های صحرایی ثبت‌شده: ")
                append(clueSummary)
            }
            if (fieldNotes.isNotBlank()) {
                append("\nمشاهدات تکمیلی صحرایی کاربر: ")
                append(fieldNotes.trim())
            }
        }
        val promptContent = content {
            image(bitmap)
            text(promptText)
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            error("پاسخی از سرویس هوش مصنوعی دریافت نشد.")
        }

        val root = JSONObject(jsonString)
        val mineralsArr = root.optJSONArray("dominantMinerals")
        val minerals = buildList {
            if (mineralsArr != null) {
                for (i in 0 until mineralsArr.length()) {
                    val m = mineralsArr.optString(i, "").trim()
                    if (m.isNotEmpty()) add(m)
                }
            }
        }
        val rawHex = root.optString("suggestedColorHex", "#78909C").trim().removePrefix("#")
        val parsedColor = rawHex.toLongOrNull(16)?.let { 0xFF000000L or (it and 0xFFFFFFL) } ?: 0xFF78909CL

        return RockAnalysisResult(
            rockNameFa = root.optString("rockNameFa", "سنگ نامشخص").ifBlank { "سنگ نامشخص" },
            rockNameEn = root.optString("rockNameEn", "Unknown"),
            category = root.optString("category", "نامشخص"),
            confidencePercent = root.optInt("confidencePercent", 50).coerceIn(0, 100),
            textureAndGrain = root.optString("textureAndGrain", ""),
            dominantMinerals = minerals,
            colorHex = parsedColor,
            engineeringNotes = root.optString("engineeringNotes", ""),
            fieldVerificationTips = root.optString("fieldVerificationTips", "")
        )
    }
}
