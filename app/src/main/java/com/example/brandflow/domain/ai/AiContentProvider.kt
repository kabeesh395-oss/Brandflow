package com.example.brandflow.domain.ai

import com.example.brandflow.domain.model.BrandGuideline
import com.example.brandflow.domain.model.CampaignPlatform
import com.example.brandflow.domain.model.PosterTemplateId

/**
 * Configurable model settings for provider-independent AI execution.
 * Bounded execution: 1 primary attempt + at most 1 fallback attempt (zero retry loops).
 */
data class AiModelConfig(
    val primaryModelName: String = DEFAULT_PRIMARY_MODEL,
    val fallbackModelName: String = DEFAULT_FALLBACK_MODEL,
    val primaryTimeoutMs: Long = 25_000L,
    val fallbackTimeoutMs: Long = 35_000L,
    val maxOutputTokens: Int = 4096,
    val maxFallbackAttempts: Int = 1
) {
    init {
        require(primaryModelName.isNotBlank()) { "Primary model name must not be blank." }
        require(fallbackModelName.isNotBlank()) { "Fallback model name must not be blank." }
        require(primaryTimeoutMs in 1_000L..60_000L) { "Primary timeout out of bounds." }
        require(fallbackTimeoutMs in 1_000L..60_000L) { "Fallback timeout out of bounds." }
        require(maxFallbackAttempts in 0..1) { "Fallback attempts must be bounded to 0 or 1." }
    }

    companion object {
        const val DEFAULT_PRIMARY_MODEL = "gemini-4-hydrogen"
        const val DEFAULT_FALLBACK_MODEL = "gemini-3.5-flash-lite"
    }
}

data class AiCampaignBrief(
    val clientRequestId: String,
    val businessName: String,
    val industry: String,
    val region: String,
    val guideline: BrandGuideline,
    val platform: CampaignPlatform,
    val campaignGoal: String,
    val explicitOfferText: String = "",
    val festivalTitle: String? = null,
    val festivalId: String? = null,
    val preferredTemplate: PosterTemplateId = PosterTemplateId.EDITORIAL_FRAME
)

data class GeneratedCampaignDraft(
    val title: String,
    val headline: String,
    val caption: String,
    val ctaText: String,
    val hashtags: List<String>,
    val visualDirectionNote: String,
    val providerModelUsed: String,
    val usedFallbackModel: Boolean
)

enum class AiFailureReason {
    TIMEOUT,
    QUOTA_EXCEEDED,
    APP_CHECK_OR_AUTH,
    MALFORMED_OUTPUT,
    CLAIM_VIOLATION,
    VALIDATION_ERROR,
    PROVIDER_UNAVAILABLE
}

sealed interface AiResult {
    data class Success(val draft: GeneratedCampaignDraft) : AiResult
    data class Failure(
        val reason: AiFailureReason,
        val userMessage: String,
        val violations: List<String> = emptyList(),
        val retryable: Boolean = true
    ) : AiResult
}

/**
 * Provider-independent AI service abstraction.
 * Allows swapping Firebase AI Logic (Phase 1) for OpenAI, Anthropic, or self-hosted gateways
 * in Antigravity without modifying presentation or domain logic.
 */
interface AiContentProvider {
    val providerName: String
    val modelConfig: AiModelConfig

    suspend fun generateCampaignDraft(
        brief: AiCampaignBrief,
        onStatusUpdate: (String) -> Unit = {}
    ): AiResult
}

/**
 * Strict pre-persistence validator ensuring every structured field meets domain and Firestore rules.
 */
object AiDraftValidator {

    fun validateStructuredFields(draft: GeneratedCampaignDraft): List<String> {
        val errors = mutableListOf<String>()
        val title = draft.title.trim()
        val headline = draft.headline.trim()
        val caption = draft.caption.trim()
        val cta = draft.ctaText.trim()

        if (title.length !in 2..120) errors += "Title must be 2–120 characters."
        if (headline.length !in 2..140) errors += "Headline must be 2–140 characters."
        if (caption.length !in 5..2200) errors += "Caption must be 5–2200 characters."
        if (cta.length !in 2..80) errors += "Call-to-action must be 2–80 characters."
        if (draft.hashtags.size > 15) errors += "Hashtags must not exceed 15 items."
        if (draft.hashtags.any { it.isBlank() || it.length > 40 }) {
            errors += "Every hashtag must be non-blank and at most 40 characters."
        }
        return errors
    }

    fun normalizeHashtags(rawTags: List<String>): List<String> =
        rawTags
            .map { tag ->
                val cleaned = tag.trim().replace(" ", "")
                if (cleaned.startsWith("#")) cleaned else "#$cleaned"
            }
            .filter { it.length in 2..40 }
            .distinctBy { it.lowercase() }
            .take(15)
}
