package com.example.brandflow.data.ai

import android.util.Log
import com.example.brandflow.domain.ai.AiCampaignBrief
import com.example.brandflow.domain.ai.AiContentProvider
import com.example.brandflow.domain.ai.AiDraftValidator
import com.example.brandflow.domain.ai.AiFailureReason
import com.example.brandflow.domain.ai.AiModelConfig
import com.example.brandflow.domain.ai.AiResult
import com.example.brandflow.domain.ai.BrandClaimGuard
import com.example.brandflow.domain.ai.ClaimGuardResult
import com.example.brandflow.domain.ai.GeneratedCampaignDraft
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
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "FirebaseAiProvider"

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

/**
 * Low-level invoker interface enabling deterministic unit testing of bounded failover,
 * timeout handling, malformed JSON handling, and anti-fabrication guardrails without network calls.
 */
fun interface StructuredAiModelInvoker {
    suspend fun invokeJsonStream(
        modelName: String,
        useFallbackThinking: Boolean,
        systemPrompt: String,
        userPrompt: String
    ): String
}

/**
 * Provider-independent AI implementation backed by Firebase AI Logic (Gemini + App Check).
 *
 * Reliability guarantees:
 * - Lazy model initialization (`by lazy`) to prevent startup crashes before App Check runs.
 * - Bounded execution: 1 primary attempt (`gemini-4-hydrogen`, ThinkingLevel.LOW) +
 *   at most 1 fallback attempt (`gemini-3.5-flash-lite`, ThinkingLevel.MINIMAL) strictly on
 *   transient availability errors (timeouts, 429 quota, 503/504 overload).
 * - Never falls back on HTTP 400/403 (App Check/auth) or CancellationException.
 * - Never fabricates a successful draft on failure.
 * - Enforces structured JSON parsing, AiDraftValidator, and BrandClaimGuard before returning Success.
 */
class FirebaseAiContentProvider(
    override val modelConfig: AiModelConfig = AiModelConfig(),
    private val customInvoker: StructuredAiModelInvoker? = null
) : AiContentProvider {

    override val providerName: String = "Firebase AI Logic (Gemini)"

    private val campaignResponseSchema: Schema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Internal campaign draft title (2-120 chars)"),
            "headline" to Schema.string(description = "Short punchy poster headline (2-140 chars)"),
            "caption" to Schema.string(description = "Brand-aligned social caption (5-2200 chars)"),
            "ctaText" to Schema.string(description = "Concise call to action (2-80 chars)"),
            "hashtags" to Schema.array(
                items = Schema.string(),
                description = "Up to 8 relevant hashtags starting with #"
            ),
            "visualDirectionNote" to Schema.string(
                description = "Brief deterministic layout guidance for poster review"
            )
        )
    )

    private fun buildGenerationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = campaignResponseSchema
        maxOutputTokens = modelConfig.maxOutputTokens
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createFirebaseModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = buildGenerationConfig(level),
        systemInstruction = content { text(systemPrompt) }
    )

    private val primaryModel by lazy {
        createFirebaseModel(
            modelName = modelConfig.primaryModelName,
            level = ThinkingLevel.LOW,
            systemPrompt = SYSTEM_INSTRUCTION
        )
    }

    private val fallbackModel by lazy {
        createFirebaseModel(
            modelName = modelConfig.fallbackModelName,
            level = ThinkingLevel.MINIMAL,
            systemPrompt = SYSTEM_INSTRUCTION
        )
    }

    override suspend fun generateCampaignDraft(
        brief: AiCampaignBrief,
        onStatusUpdate: (String) -> Unit
    ): AiResult {
        if (brief.campaignGoal.trim().length < 4) {
            return AiResult.Failure(
                reason = AiFailureReason.VALIDATION_ERROR,
                userMessage = "Enter a clear campaign goal (at least 4 characters) before generating.",
                retryable = false
            )
        }

        val userPrompt = buildPrompt(brief)
        onStatusUpdate("Drafting grounded copy with ${modelConfig.primaryModelName}...")

        val rawResult = executeBoundedWithSingleFallback(
            userPrompt = userPrompt,
            onFallback = {
                onStatusUpdate("Primary model busy; running single fallback on ${modelConfig.fallbackModelName}...")
            }
        )

        val (jsonString, modelUsed, usedFallback) = when (rawResult) {
            is RawExecutionResult.Success -> Triple(
                rawResult.rawJson,
                rawResult.modelUsed,
                rawResult.usedFallback
            )
            is RawExecutionResult.Failure -> return rawResult.failure
        }

        // Strict structured JSON parsing without regex/markdown code-fence stripping
        val parsedDraft = parseStructuredDraft(jsonString, modelUsed, usedFallback)
            ?: return AiResult.Failure(
                reason = AiFailureReason.MALFORMED_OUTPUT,
                userMessage = "AI returned malformed or incomplete JSON. No draft was saved. Please retry.",
                retryable = true
            )

        // Strict pre-persistence field validation
        val fieldErrors = AiDraftValidator.validateStructuredFields(parsedDraft)
        if (fieldErrors.isNotEmpty()) {
            return AiResult.Failure(
                reason = AiFailureReason.VALIDATION_ERROR,
                userMessage = "Generated draft failed field validation and was not saved.",
                violations = fieldErrors,
                retryable = true
            )
        }

        // Strict anti-fabrication & Brand Memory guardrail
        return when (val guard = BrandClaimGuard.validate(parsedDraft, brief)) {
            ClaimGuardResult.Passed -> AiResult.Success(parsedDraft)
            is ClaimGuardResult.Blocked -> AiResult.Failure(
                reason = AiFailureReason.CLAIM_VIOLATION,
                userMessage = "Blocked by Brand Claim Guard to prevent unverified prices, discounts, contact details, or banned phrases.",
                violations = guard.violations,
                retryable = true
            )
        }
    }

    private sealed interface RawExecutionResult {
        data class Success(
            val rawJson: String,
            val modelUsed: String,
            val usedFallback: Boolean
        ) : RawExecutionResult

        data class Failure(val failure: AiResult.Failure) : RawExecutionResult
    }

    private suspend fun executeBoundedWithSingleFallback(
        userPrompt: String,
        onFallback: () -> Unit
    ): RawExecutionResult {
        val primaryFailure: Exception = try {
            val raw = withTimeout(modelConfig.primaryTimeoutMs) {
                invokeModel(
                    modelName = modelConfig.primaryModelName,
                    isFallback = false,
                    userPrompt = userPrompt
                )
            }
            if (raw.isBlank()) {
                return RawExecutionResult.Failure(
                    AiResult.Failure(
                        reason = AiFailureReason.MALFORMED_OUTPUT,
                        userMessage = "AI model returned an empty response. Please try again.",
                        retryable = true
                    )
                )
            }
            return RawExecutionResult.Success(raw, modelConfig.primaryModelName, usedFallback = false)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${modelConfig.primaryTimeoutMs}ms", e)
            e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e) || modelConfig.maxFallbackAttempts == 0) {
                Log.e(TAG, "Primary model failed with non-transient error", e)
                return RawExecutionResult.Failure(mapExceptionToFailure(e))
            }
            Log.w(TAG, "Primary model hit transient failure; invoking single fallback", e)
            e
        }

        if (modelConfig.maxFallbackAttempts == 0) {
            return RawExecutionResult.Failure(mapExceptionToFailure(primaryFailure))
        }

        onFallback()

        return try {
            val fallbackRaw = withTimeout(modelConfig.fallbackTimeoutMs) {
                invokeModel(
                    modelName = modelConfig.fallbackModelName,
                    isFallback = true,
                    userPrompt = userPrompt
                )
            }
            if (fallbackRaw.isBlank()) {
                RawExecutionResult.Failure(
                    AiResult.Failure(
                        reason = AiFailureReason.MALFORMED_OUTPUT,
                        userMessage = "Fallback model returned an empty response. Please retry.",
                        retryable = true
                    )
                )
            } else {
                RawExecutionResult.Success(
                    rawJson = fallbackRaw,
                    modelUsed = modelConfig.fallbackModelName,
                    usedFallback = true
                )
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "Fallback model also timed out", e)
            RawExecutionResult.Failure(
                AiResult.Failure(
                    reason = AiFailureReason.TIMEOUT,
                    userMessage = "AI generation timed out after primary and fallback attempts. Please try again.",
                    retryable = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback model failed", e)
            RawExecutionResult.Failure(mapExceptionToFailure(e))
        }
    }

    private suspend fun invokeModel(
        modelName: String,
        isFallback: Boolean,
        userPrompt: String
    ): String {
        val injected = customInvoker
        if (injected != null) {
            return injected.invokeJsonStream(
                modelName = modelName,
                useFallbackThinking = isFallback,
                systemPrompt = SYSTEM_INSTRUCTION,
                userPrompt = userPrompt
            )
        }
        val model = if (isFallback) fallbackModel else primaryModel
        val buffer = StringBuilder()
        model.generateContentStream(userPrompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private fun parseStructuredDraft(
        rawJson: String,
        modelUsed: String,
        usedFallback: Boolean
    ): GeneratedCampaignDraft? {
        return try {
            val obj = JSONObject(rawJson.trim())
            val title = obj.optString("title", "").trim()
            val headline = obj.optString("headline", "").trim()
            val caption = obj.optString("caption", "").trim()
            val ctaText = obj.optString("ctaText", "").trim()
            val visualNote = obj.optString("visualDirectionNote", "").trim()
            val tagsArray = obj.optJSONArray("hashtags")
            val rawTags = if (tagsArray != null) {
                (0 until tagsArray.length()).mapNotNull { idx ->
                    tagsArray.optString(idx, "").takeIf { it.isNotBlank() }
                }
            } else {
                emptyList()
            }

            if (title.isEmpty() || headline.isEmpty() || caption.isEmpty() || ctaText.isEmpty()) {
                return null
            }

            GeneratedCampaignDraft(
                title = title.take(120),
                headline = headline.take(140),
                caption = caption.take(2200),
                ctaText = ctaText.take(80),
                hashtags = AiDraftValidator.normalizeHashtags(rawTags),
                visualDirectionNote = visualNote.take(240),
                providerModelUsed = modelUsed,
                usedFallbackModel = usedFallback
            )
        } catch (_: JSONException) {
            null
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is TimeoutCancellationException) {
            return true
        }
        val msg = e.message.orEmpty().lowercase()
        if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
            return false
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
            TRANSIENT_PHRASES.any { it in msg }
    }

    private fun mapExceptionToFailure(e: Exception): AiResult.Failure {
        val msg = e.message.orEmpty()
        val lower = msg.lowercase()
        return when {
            e is TimeoutCancellationException || e is RequestTimeoutException -> AiResult.Failure(
                reason = AiFailureReason.TIMEOUT,
                userMessage = "AI generation timed out. No draft was saved—please retry.",
                retryable = true
            )
            e is QuotaExceededException || "quota" in lower || "429" in lower || "resource_exhausted" in lower -> AiResult.Failure(
                reason = AiFailureReason.QUOTA_EXCEEDED,
                userMessage = "AI provider quota or rate limit reached. Wait a moment and retry.",
                retryable = true
            )
            "app check" in lower || "403" in lower || "401" in lower -> AiResult.Failure(
                reason = AiFailureReason.APP_CHECK_OR_AUTH,
                userMessage = "Firebase App Check or authentication attestation failed (HTTP 403/401). Verify App Check debug/release setup.",
                retryable = false
            )
            else -> AiResult.Failure(
                reason = AiFailureReason.PROVIDER_UNAVAILABLE,
                userMessage = e.localizedMessage?.take(180) ?: "AI provider could not complete the request.",
                retryable = true
            )
        }
    }

    private fun buildPrompt(brief: AiCampaignBrief): String {
        val bannedText = if (brief.guideline.bannedPhrases.isEmpty()) {
            "None"
        } else {
            brief.guideline.bannedPhrases.joinToString(", ")
        }
        val offerLine = brief.explicitOfferText.trim().ifBlank { "NONE PROVIDED — DO NOT INVENT ANY PRICE, DISCOUNT, OR PROMO." }
        val contactLine = brief.guideline.contactLine.trim().ifBlank { "NONE PROVIDED — DO NOT INVENT ANY PHONE, EMAIL, OR URL." }
        val festivalLine = brief.festivalTitle?.trim().takeIf { !it.isNullOrBlank() } ?: "None"

        return """
            Business Name: ${brief.businessName}
            Industry: ${brief.industry}
            Market Region: ${brief.region}
            Brand Tagline: ${brief.guideline.tagline.ifBlank { "Not specified" }}
            Brand Voice & Tone: ${brief.guideline.voiceTone}
            Target Audience: ${brief.guideline.targetAudience.ifBlank { "General customers" }}
            Verified Contact Line (only contact info allowed): $contactLine
            Banned Phrases (NEVER use): $bannedText

            Target Social Platform: ${brief.platform.label}
            Festival / Calendar Anchor: $festivalLine
            Campaign Goal: ${brief.campaignGoal.trim()}
            Explicit Offer / Price Supplied by Business: $offerLine

            STRICT RULES:
            1. Never invent prices, currency figures, percentage discounts, BOGO deals, or free shipping unless explicitly present above.
            2. Never invent phone numbers, email addresses, website URLs, addresses, or business awards.
            3. Never use any banned phrase listed above.
            4. Keep headline crisp for a deterministic graphic poster (under 75 chars preferred).
            5. Return valid JSON strictly matching the schema.
        """.trimIndent()
    }

    companion object {
        private const val SYSTEM_INSTRUCTION =
            "You are BrandFlow AI's grounded marketing copywriter. Write concise, editorial-grade social campaign drafts strictly faithful to the supplied Brand Memory and explicit campaign brief. Never fabricate prices, discounts, phone numbers, URLs, emails, or unsupported claims."
    }
}
