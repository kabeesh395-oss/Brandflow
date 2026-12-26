package com.example.brandflow.domain.ai

import com.example.brandflow.domain.model.BrandGuideline

sealed interface ClaimGuardResult {
    data object Passed : ClaimGuardResult
    data class Blocked(val violations: List<String>) : ClaimGuardResult
}

/**
 * Anti-fabrication guardrail inspecting AI-generated marketing copy against verified Brand Memory
 * and the user's explicit campaign brief.
 *
 * Blocks:
 * 1. Banned phrases configured in Brand Memory.
 * 2. Invented currency prices (₹, $, €, £, Rs, INR, USD) not present in explicit user input.
 * 3. Invented percentage discounts or promo formulas (e.g. "25% off", "BOGO", "Buy 1 Get 1", "free delivery")
 *    not explicitly stated by the user.
 * 4. Invented phone numbers, email addresses, or URLs not matching verified Brand Memory contactLine
 *    or explicit brief text.
 */
object BrandClaimGuard {

    private val priceRegex = Regex(
        """(?i)(₹|\$|€|£|\b(?:rs\.?|inr|usd|eur|gbp))\s*(\d+(?:,\d+)*(?:\.\d+)?)"""
    )
    // Match the whole percentage token, including decimal values and a trailing '%'.
    private val discountPercentRegex = Regex("""(?<![\d.])\d+(?:\.\d+)?\s*%""")
    private val promoFormulaRegex = Regex(
        """(?i)\b(?:buy\s*\d+\s*get\s*\d+|bogo|flat\s*\d+%|free\s+shipping|free\s+delivery|100%\s*guaranteed|lowest\s+price)\b"""
    )
    private val emailRegex = Regex(
        """(?i)\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b"""
    )
    private val urlRegex = Regex(
        """(?i)\b(?:https?://|www\.)[a-z0-9.-]+\.[a-z]{2,}(?:/[^\s]*)?\b"""
    )
    private val phoneRegex = Regex(
        """(?<!\d)(?:\+?\d[\d\s\-()]{7,16}\d)(?!\d)"""
    )

    private fun priceKey(match: MatchResult): Pair<String, java.math.BigDecimal> {
        val currency = when (match.groupValues[1].lowercase().trimEnd('.')) {
            "₹", "rs", "inr" -> "inr"
            "$", "usd" -> "usd"
            "€", "eur" -> "eur"
            "£", "gbp" -> "gbp"
            else -> error("Unexpected currency")
        }
        return currency to match.groupValues[2].replace(",", "").toBigDecimal().stripTrailingZeros()
    }

    fun validate(
        draft: GeneratedCampaignDraft,
        brief: AiCampaignBrief,
        guideline: BrandGuideline = brief.guideline
    ): ClaimGuardResult {
        val violations = mutableListOf<String>()
        val combinedGenerated = listOf(
            draft.title,
            draft.headline,
            draft.caption,
            draft.ctaText,
            draft.hashtags.joinToString(" ")
        ).joinToString("\n")
        val normalizedGenerated = combinedGenerated.lowercase()

        val authorizedOfferSource = listOf(
            brief.explicitOfferText,
            brief.campaignGoal
        ).joinToString("\n").lowercase()

        val authorizedContactSource = listOf(
            guideline.contactLine,
            brief.campaignGoal,
            brief.explicitOfferText
        ).joinToString("\n").lowercase()

        // 1. Banned phrases from Brand Memory
        guideline.bannedPhrases
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { banned ->
                if (normalizedGenerated.contains(banned.lowercase())) {
                    violations += "Contains banned Brand Memory phrase: \"$banned\"."
                }
            }

        // 2. Invented monetary prices: require the exact authorized currency and amount.
        val authorizedPrices = priceRegex.findAll(authorizedOfferSource).map(::priceKey).toSet()
        priceRegex.findAll(combinedGenerated).forEach { match ->
            val token = match.value.trim()
            if (priceKey(match) !in authorizedPrices) {
                violations += "Unverified price \"$token\" was not supplied in the campaign brief or offer."
            }
        }

        // 3. Invented percentage discounts. Compare complete tokens, not substrings.
        val authorizedPercentages = discountPercentRegex.findAll(authorizedOfferSource)
            .map { match -> match.value.filterNot { it.isWhitespace() } }
            .toSet()
        discountPercentRegex.findAll(combinedGenerated).forEach { match ->
            val token = match.value.trim()
            if (token.filterNot { it.isWhitespace() } !in authorizedPercentages) {
                violations += "Unverified discount \"$token\" was not supplied in the explicit offer."
            }
        }

        // 4. Invented promotional / guarantee claims
        promoFormulaRegex.findAll(combinedGenerated).forEach { match ->
            val token = match.value.trim()
            if (!authorizedOfferSource.contains(token.lowercase())) {
                violations += "Unsupported promotional claim \"$token\" was not provided by the business."
            }
        }

        // 5. Invented email addresses
        emailRegex.findAll(combinedGenerated).forEach { match ->
            val email = match.value.trim().lowercase()
            if (!authorizedContactSource.contains(email)) {
                violations += "Unverified email \"$email\" is absent from Brand Memory contact details."
            }
        }

        // 6. Invented URLs
        urlRegex.findAll(combinedGenerated).forEach { match ->
            val url = match.value.trim().lowercase().trimEnd('.', ',', ';')
            val bareDomain = url.removePrefix("https://").removePrefix("http://").removePrefix("www.")
            if (!authorizedContactSource.contains(url) && !authorizedContactSource.contains(bareDomain)) {
                violations += "Unverified website URL \"$url\" is absent from Brand Memory contact details."
            }
        }

        // 7. Invented phone numbers
        val authorizedPhoneDigits = phoneRegex.findAll(authorizedContactSource)
            .map { it.value.filter { ch -> ch.isDigit() } }
            .filter { it.length >= 8 }
            .toSet()
        phoneRegex.findAll(combinedGenerated).forEach { match ->
            val raw = match.value.trim()
            val digits = raw.filter { it.isDigit() }
            if (digits.length >= 8 && authorizedPhoneDigits.none { it.endsWith(digits.takeLast(8)) || digits.endsWith(it.takeLast(8)) }) {
                violations += "Unverified phone number \"$raw\" is absent from Brand Memory contact details."
            }
        }

        val distinctViolations = violations.distinct()
        return if (distinctViolations.isEmpty()) {
            ClaimGuardResult.Passed
        } else {
            ClaimGuardResult.Blocked(distinctViolations)
        }
    }
}
