package com.example.brandflow.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AutomationMode(val displayName: String, val summary: String) {
    MANUAL(
        displayName = "Manual Only",
        summary = "Drafts remain local/manual; user exports posters and copy manually."
    ),
    APPROVAL_REQUIRED(
        displayName = "Approval Required",
        summary = "Every draft must pass explicit review before marked ready; autonomous publishing is disabled."
    );

    companion object {
        fun fromRaw(raw: String?): AutomationMode =
            entries.firstOrNull { it.name == raw } ?: APPROVAL_REQUIRED
    }
}

enum class CampaignPlatform(val label: String) {
    INSTAGRAM("Instagram"),
    LINKEDIN("LinkedIn"),
    WHATSAPP("WhatsApp"),
    FACEBOOK("Facebook"),
    X("X");

    companion object {
        fun fromRaw(raw: String?): CampaignPlatform =
            entries.firstOrNull { it.name == raw } ?: INSTAGRAM
    }
}

enum class PosterTemplateId(val displayName: String, val subtitle: String) {
    EDITORIAL_FRAME("Editorial Frame", "Clean gallery border with centered headline & footer bar"),
    BOLD_PROMO_SPLIT("Bold Promo Split", "High-contrast indigo header block with crisp offer band"),
    FESTIVAL_RIBBON("Festival Ribbon", "Warm alabaster layout with coral celebratory ribbon");

    companion object {
        fun fromRaw(raw: String?): PosterTemplateId =
            entries.firstOrNull { it.name == raw } ?: EDITORIAL_FRAME
    }
}

enum class DraftStatus(val displayName: String) {
    DRAFT("Draft"),
    PENDING_APPROVAL("Pending Approval"),
    APPROVED("Approved (Ready)"),
    CHANGES_REQUESTED("Changes Requested");

    companion object {
        fun fromRaw(raw: String?): DraftStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class FestivalDateType(val displayName: String) {
    FIXED_DATE("Fixed Date"),
    VARIABLE_LUNAR_REGIONAL("Variable Lunar / Regional");

    companion object {
        fun fromRaw(raw: String?): FestivalDateType =
            entries.firstOrNull { it.name == raw } ?: FIXED_DATE
    }
}

enum class FestivalVerificationStatus(val displayName: String) {
    VERIFIED_FIXED("Verified Fixed Date"),
    YEAR_VERIFIED("Year-Verified Date"),
    UNVERIFIED_NEEDS_REVIEW("Unverified — Needs Review");

    companion object {
        fun fromRaw(raw: String?): FestivalVerificationStatus =
            entries.firstOrNull { it.name == raw } ?: UNVERIFIED_NEEDS_REVIEW
    }
}

enum class AuditTrustOrigin(val displayName: String) {
    CLIENT_APPEND_ONLY("Client-Logged (Append-Only)"),
    SERVER_VERIFIED("Server-Verified (Backend Required)");

    companion object {
        fun fromRaw(raw: String?): AuditTrustOrigin =
            entries.firstOrNull { it.name == raw } ?: CLIENT_APPEND_ONLY
    }
}

enum class AuditAction {
    WORKSPACE_CREATED,
    WORKSPACE_UPDATED,
    BRAND_MEMORY_UPDATED,
    DRAFT_CREATED,
    DRAFT_EDITED,
    DRAFT_SUBMITTED,
    DRAFT_APPROVED,
    DRAFT_CHANGES_REQUESTED,
    DRAFT_REOPENED,
    EVENT_CREATED;

    companion object {
        fun fromRaw(raw: String?): AuditAction =
            entries.firstOrNull { it.name == raw } ?: DRAFT_EDITED
    }
}

enum class AuditTargetType {
    WORKSPACE,
    BRAND_MEMORY,
    DRAFT,
    EVENT;

    companion object {
        fun fromRaw(raw: String?): AuditTargetType =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

@Keep
@IgnoreExtraProperties
data class BusinessWorkspace(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val industry: String = "",
    val region: String = "",
    val automationMode: String = AutomationMode.APPROVAL_REQUIRED.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun automationModeEnum(): AutomationMode = AutomationMode.fromRaw(automationMode)
}

@Keep
@IgnoreExtraProperties
data class BrandGuideline(
    @DocumentId val id: String = "guideline",
    val ownerUid: String = "",
    val businessId: String = "",
    val tagline: String = "",
    val voiceTone: String = "Clear, trustworthy, editorial",
    val targetAudience: String = "",
    val primaryColorHex: String = "#665EF3",
    val accentColorHex: String = "#12B76A",
    val contactLine: String = "",
    val bannedPhrases: List<String> = emptyList(),
    val remoteAssetId: String? = null,
    val remoteAssetProvider: String? = null,
    val remoteAssetObjectKey: String? = null,
    val remoteAssetChecksumSha256: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CampaignDraft(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val businessId: String = "",
    val clientRequestId: String = "",
    val title: String = "",
    val platformTarget: String = CampaignPlatform.INSTAGRAM.name,
    val festivalId: String? = null,
    val headline: String = "",
    val caption: String = "",
    val ctaText: String = "",
    val hashtags: List<String> = emptyList(),
    val posterTemplateId: String = PosterTemplateId.EDITORIAL_FRAME.name,
    val explicitOfferText: String? = null,
    val status: String = DraftStatus.DRAFT.name,
    val version: Long = 1L,
    val reviewerNote: String? = null,
    val providerModel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): DraftStatus = DraftStatus.fromRaw(status)
    fun platformEnum(): CampaignPlatform = CampaignPlatform.fromRaw(platformTarget)
    fun templateEnum(): PosterTemplateId = PosterTemplateId.fromRaw(posterTemplateId)
}

@Keep
@IgnoreExtraProperties
data class MarketingEvent(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val businessId: String = "",
    val title: String = "",
    val dateIso: String = "",
    val country: String = "GLOBAL",
    val state: String = "",
    val language: String = "en",
    val dateType: String = FestivalDateType.FIXED_DATE.name,
    val dateSource: String = "",
    val verificationStatus: String = FestivalVerificationStatus.UNVERIFIED_NEEDS_REVIEW.name,
    val businessRelevance: String = "",
    val category: String = "",
    val suggestedAngle: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun dateTypeEnum(): FestivalDateType = FestivalDateType.fromRaw(dateType)
    fun verificationStatusEnum(): FestivalVerificationStatus =
        FestivalVerificationStatus.fromRaw(verificationStatus)
}

@Keep
@IgnoreExtraProperties
data class AuditLogEntry(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val businessId: String = "",
    val actorUid: String = "",
    val trustOrigin: String = AuditTrustOrigin.CLIENT_APPEND_ONLY.name,
    val action: String = AuditAction.DRAFT_CREATED.name,
    val targetType: String = AuditTargetType.DRAFT.name,
    val targetId: String = "",
    val fromStatus: String? = null,
    val toStatus: String? = null,
    val draftVersion: Long? = null,
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun trustOriginEnum(): AuditTrustOrigin = AuditTrustOrigin.fromRaw(trustOrigin)
    fun actionEnum(): AuditAction = AuditAction.fromRaw(action)
}
