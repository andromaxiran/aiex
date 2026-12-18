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

private const val FAULT_TAG = "FaultAnalysisService"
private const val FAULT_PRIMARY_TIMEOUT_MS = 25_000L
private const val FAULT_FALLBACK_TIMEOUT_MS = 35_000L

private val FAULT_TRANSIENT_HTTP = Regex("\\b(?:429|503|504)\\b")
private val FAULT_NON_TRANSIENT_HTTP = Regex("\\b(?:400|401|403)\\b")

class FaultOnlineAnalysisService {

    private val faultSchema = Schema.obj(
        properties = mapOf(
            "faultCategory" to Schema.enumeration(
                values = listOf("NORMAL", "REVERSE", "THRUST", "STRIKE_SLIP", "FRACTURE_ZONE"),
                description = "نوع گسل تشخیص‌داده‌شده"
            ),
            "confidencePercent" to Schema.integer(description = "درصد اطمینان بین 0 تا 100"),
            "estimatedDipDeg" to Schema.integer(description = "زاویه شیب تقریبی صفحه گسل بین 5 تا 90 درجه"),
            "displacementSummary" to Schema.string(description = "توصیف حرکت فرادیواره و کف‌دیواره یا جابه‌جایی افقی به فارسی"),
            "visualEvidenceSummary" to Schema.string(description = "شواهد بصری لایه‌بندی، کشیدگی لایه (Drag Fold) یا زون خردشده در تصویر"),
            "engineeringHazards" to Schema.string(description = "ریسک‌های ژئوتکنیکی و مهندسی گسل در سازه یا تونل به فارسی"),
            "fieldVerificationTips" to Schema.string(description = "توصیه بررسی صحرایی برای تأیید قطعی نوع گسل به فارسی")
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = faultSchema
        maxOutputTokens = 3072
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
                    "شما یک زمین‌شناس ساختمانی (Structural Geologist) متخصص در تحلیل گسل‌ها و زمین‌ساخت صحرایی هستید. " +
                        "تصویر رخنمون سنگی را از نظر صفحه گسل، جابه‌جایی فرادیواره و کف‌دیواره، خمیدگی لایه‌ها (Drag folds)، " +
                        "زاویه شیب صفحه گسل و زون برشی تحلیل کرده و دقیقاً طبق اسکیمای JSON پاسخ علمی و کوتاه به زبان فارسی بدهید."
                )
            }
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || FAULT_NON_TRANSIENT_HTTP.containsMatchIn(msg)) return false
            return FAULT_TRANSIENT_HTTP.containsMatchIn(msg) || "unavailable" in msg || "overloaded" in msg
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(FAULT_PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(FAULT_TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(FAULT_TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FAULT_FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun identifyFault(
        bitmap: Bitmap,
        fieldNotes: String,
        fieldClues: FaultFieldClues = FaultFieldClues(),
        overlayBitmap: Bitmap? = null
    ): FaultAnalysisResult {
        val clueSummary = fieldClues.toPromptSummary()
        val promptText = buildString {
            append("نوع گسل موجود در این تصویر رخنمون زمین‌شناسی را تشخیص دهید (عادی، معکوس، راندگی، امتدادلغز یا زون خردشده).")
            if (clueSummary.isNotBlank()) {
                append("\nمشاهدات صحرایی ثبت‌شده: ")
                append(clueSummary)
            }
            if (fieldNotes.isNotBlank()) {
                append("\nیادداشت کاربر: ")
                append(fieldNotes.trim())
            }
        }
        val promptContent = content {
            image(bitmap)
            text(promptText)
        }

        val jsonString = runWithFallback { model ->
            val sb = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            sb.toString()
        }

        if (jsonString.isBlank()) {
            error("پاسخی از سرویس هوش مصنوعی دریافت نشد.")
        }

        val root = JSONObject(jsonString)
        val catStr = root.optString("faultCategory", "NORMAL")
        val type = runCatching { FaultClassificationType.valueOf(catStr) }
            .getOrDefault(FaultClassificationType.NORMAL)
        val dip = root.optInt("estimatedDipDeg", 55).toFloat().coerceIn(5f, 90f)

        return FaultAnalysisResult(
            faultType = type,
            faultNameFa = type.titleFa,
            faultNameEn = type.titleEn,
            tectonicRegimeFa = type.regimeFa,
            confidencePercent = root.optInt("confidencePercent", 72).coerceIn(0, 100),
            measuredDipDeg = dip,
            displacementSummary = root.optString("displacementSummary", ""),
            visualEvidenceSummary = root.optString("visualEvidenceSummary", ""),
            engineeringHazards = root.optString("engineeringHazards", ""),
            fieldVerificationTips = root.optString("fieldVerificationTips", ""),
            colorHex = type.colorHex,
            structureKind = type.structureKind,
            isOfflineResult = false,
            overlayBitmap = overlayBitmap,
            alternatives = emptyList()
        )
    }
}
