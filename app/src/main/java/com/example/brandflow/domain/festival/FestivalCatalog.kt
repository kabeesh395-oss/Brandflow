package com.example.brandflow.domain.festival

import com.example.brandflow.domain.model.FestivalDateType
import com.example.brandflow.domain.model.FestivalVerificationStatus
import com.example.brandflow.domain.model.MarketingEvent

/**
 * Curated Festival & Marketing Calendar intelligence separating fixed-date Gregorian events
 * from variable-date lunar/regional events that require annual verification.
 *
 * Hard invariant:
 * - Unverified festival campaigns MUST NEVER be automatically published.
 */
object FestivalCatalog {

    val curatedEvents: List<MarketingEvent> = listOf(
        MarketingEvent(
            id = "global_new_year",
            title = "New Year's Day",
            dateIso = "2027-01-01",
            country = "GLOBAL",
            state = "ALL",
            language = "en",
            dateType = FestivalDateType.FIXED_DATE.name,
            dateSource = "Gregorian Fixed Calendar (Jan 1 annually)",
            verificationStatus = FestivalVerificationStatus.VERIFIED_FIXED.name,
            businessRelevance = "Annual kickoff, new offerings, customer appreciation",
            category = "Global Fixed Holiday",
            suggestedAngle = "Share an editorial gratitude message and highlight what your brand stands for in the new year."
        ),
        MarketingEvent(
            id = "in_tn_pongal",
            title = "Thai Pongal / Makar Sankranti",
            dateIso = "2027-01-15",
            country = "IN",
            state = "TN",
            language = "ta",
            dateType = FestivalDateType.VARIABLE_LUNAR_REGIONAL.name,
            dateSource = "Tamil Solar Almanac (requires annual panchanga check)",
            verificationStatus = FestivalVerificationStatus.UNVERIFIED_NEEDS_REVIEW.name,
            businessRelevance = "Retail, food & beverage, textiles, regional hospitality",
            category = "Regional Harvest Festival",
            suggestedAngle = "Celebrate harvest warmth, craftsmanship, and family traditions with verified regional greetings."
        ),
        MarketingEvent(
            id = "in_republic_day",
            title = "Republic Day (India)",
            dateIso = "2027-01-26",
            country = "IN",
            state = "ALL",
            language = "en",
            dateType = FestivalDateType.FIXED_DATE.name,
            dateSource = "Government of India Fixed National Calendar (Jan 26)",
            verificationStatus = FestivalVerificationStatus.VERIFIED_FIXED.name,
            businessRelevance = "Local crafts, Made-in-India brands, community institutions",
            category = "National Fixed Holiday",
            suggestedAngle = "Spotlight local artisans, community values, or verified store hours for the national holiday."
        ),
        MarketingEvent(
            id = "global_womens_day",
            title = "International Women's Day",
            dateIso = "2027-03-08",
            country = "GLOBAL",
            state = "ALL",
            language = "en",
            dateType = FestivalDateType.FIXED_DATE.name,
            dateSource = "United Nations Fixed Calendar (Mar 8)",
            verificationStatus = FestivalVerificationStatus.VERIFIED_FIXED.name,
            businessRelevance = "All B2C and B2B brands highlighting founders, teams, and customers",
            category = "Global Observance",
            suggestedAngle = "Feature authentic team stories or customer spotlights rather than generic discount slogans."
        ),
        MarketingEvent(
            id = "in_eid_ul_fitr",
            title = "Eid al-Fitr (Moon Sighting Dependent)",
            dateIso = "2027-03-10",
            country = "IN",
            state = "ALL",
            language = "en",
            dateType = FestivalDateType.VARIABLE_LUNAR_REGIONAL.name,
            dateSource = "Hijri Lunar Calendar — subject to local moon sighting verification",
            verificationStatus = FestivalVerificationStatus.UNVERIFIED_NEEDS_REVIEW.name,
            businessRelevance = "Food & gifting, apparel, family retail, hospitality",
            category = "Lunar Festival",
            suggestedAngle = "Prepare warm festive greetings and gift showcase drafts early; confirm exact moon-sighting date before posting."
        ),
        MarketingEvent(
            id = "in_tn_puthandu",
            title = "Tamil New Year (Puthandu)",
            dateIso = "2027-04-14",
            country = "IN",
            state = "TN",
            language = "ta",
            dateType = FestivalDateType.VARIABLE_LUNAR_REGIONAL.name,
            dateSource = "Tamil Solar Calendar (Chithirai 1 — confirm annual civil date)",
            verificationStatus = FestivalVerificationStatus.YEAR_VERIFIED.name,
            businessRelevance = "Regional businesses, jewelry, dining, local services",
            category = "Regional New Year",
            suggestedAngle = "Send warm Puthandu greetings aligned with your brand's voice and verified local store details."
        ),
        MarketingEvent(
            id = "in_independence_day",
            title = "Independence Day (India)",
            dateIso = "2027-08-15",
            country = "IN",
            state = "ALL",
            language = "en",
            dateType = FestivalDateType.FIXED_DATE.name,
            dateSource = "Government of India Fixed National Calendar (Aug 15)",
            verificationStatus = FestivalVerificationStatus.VERIFIED_FIXED.name,
            businessRelevance = "Consumer brands, local services, education, community campaigns",
            category = "National Fixed Holiday",
            suggestedAngle = "Celebrate heritage and local craftsmanship with a clean, dignified visual layout."
        ),
        MarketingEvent(
            id = "in_diwali",
            title = "Diwali / Deepavali",
            dateIso = "2027-10-29",
            country = "IN",
            state = "ALL",
            language = "en",
            dateType = FestivalDateType.VARIABLE_LUNAR_REGIONAL.name,
            dateSource = "Hindu Lunisolar Calendar (Amavasya — confirm regional date for TN vs North India)",
            verificationStatus = FestivalVerificationStatus.UNVERIFIED_NEEDS_REVIEW.name,
            businessRelevance = "High-season retail, sweets, decor, fashion, gifting",
            category = "Lunar Festival",
            suggestedAngle = "Build festive collection teasers and verified holiday hours; confirm exact regional Deepavali date before launch."
        ),
        MarketingEvent(
            id = "global_christmas",
            title = "Christmas Day",
            dateIso = "2026-12-25",
            country = "GLOBAL",
            state = "ALL",
            language = "en",
            dateType = FestivalDateType.FIXED_DATE.name,
            dateSource = "Gregorian Fixed Calendar (Dec 25 annually)",
            verificationStatus = FestivalVerificationStatus.VERIFIED_FIXED.name,
            businessRelevance = "Retail, hospitality, gifting, seasonal menus",
            category = "Global Fixed Holiday",
            suggestedAngle = "Highlight seasonal favorites, gift cards, or verified holiday opening hours."
        )
    )

    /**
     * Hard safety rule: NEVER automatically publish an unverified festival campaign.
     * In Phase 1, autonomous publishing is disabled globally; even when Phase 2 automation
     * arrives, UNVERIFIED_NEEDS_REVIEW events must always remain blocked from auto-publish.
     */
    fun isEligibleForFutureAutoPublish(event: MarketingEvent): Boolean =
        false // Phase 1 global lock: autonomous publishing disabled; also requires verified date in Phase 2+

    fun requiresManualDateVerification(event: MarketingEvent): Boolean =
        event.verificationStatusEnum() == FestivalVerificationStatus.UNVERIFIED_NEEDS_REVIEW ||
            event.dateTypeEnum() == FestivalDateType.VARIABLE_LUNAR_REGIONAL
}
