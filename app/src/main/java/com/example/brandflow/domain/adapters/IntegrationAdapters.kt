package com.example.brandflow.domain.adapters

import com.example.brandflow.domain.model.BrandAssetRef
import com.example.brandflow.domain.model.CampaignPlatform

enum class AdapterConnectionStatus(val label: String) {
    NOT_CONNECTED("Not Connected (Phase 1 Contract)"),
    REQUIRES_APPROVAL("Requires Paid / External Approval")
}

data class IntegrationContractCard(
    val id: String,
    val title: String,
    val status: AdapterConnectionStatus,
    val phase1Summary: String,
    val officialApiOrOssNote: String,
    val costOrBlockerNote: String
)

// =============================================================================
// 1. Replaceable Remote Asset Storage Adapter (S3 / R2 / MinIO / Cloud Storage)
// =============================================================================
interface RemoteAssetStorageAdapter {
    val providerId: String
    val isConfigured: Boolean

    suspend fun uploadBrandLogo(
        businessId: String,
        localAsset: BrandAssetRef.LocalPersistentAsset
    ): Result<BrandAssetRef.RemoteCloudAsset>
}

class UnconfiguredRemoteAssetStorage : RemoteAssetStorageAdapter {
    override val providerId: String = "unconfigured"
    override val isConfigured: Boolean = false

    override suspend fun uploadBrandLogo(
        businessId: String,
        localAsset: BrandAssetRef.LocalPersistentAsset
    ): Result<BrandAssetRef.RemoteCloudAsset> = Result.failure(
        UnsupportedOperationException(
            "Remote cloud asset storage is not configured in Phase 1. Logos remain durable on this device only (Firebase Cloud Storage requires Blaze billing or an approved S3/R2/MinIO adapter)."
        )
    )
}

// =============================================================================
// 2. Official Social Publishing Adapter (Autonomous Publishing Disabled)
// =============================================================================
interface SocialPublishingAdapter {
    val platform: CampaignPlatform
    val officialApiName: String
    val isConnected: Boolean
    val autonomousPublishingAllowed: Boolean

    suspend fun publishApprovedDraft(draftId: String): Result<String>
}

class UnconfiguredSocialPublishingAdapter(
    override val platform: CampaignPlatform,
    override val officialApiName: String
) : SocialPublishingAdapter {
    override val isConnected: Boolean = false
    override val autonomousPublishingAllowed: Boolean = false

    override suspend fun publishApprovedDraft(draftId: String): Result<String> = Result.failure(
        UnsupportedOperationException(
            "$officialApiName is not connected. Official OAuth app review, backend token vaulting, and explicit publishing rollout are deferred to Phase 2+."
        )
    )
}

// =============================================================================
// 3. Reels & Media Processing Pipeline Adapter (Media3 / FFmpeg Boundary)
// =============================================================================
interface MediaPipelineAdapter {
    val engineName: String
    val isConfigured: Boolean
    val licenseNote: String
}

class UnconfiguredMediaPipelineAdapter : MediaPipelineAdapter {
    override val engineName: String = "Media3 Transformer / Server FFmpeg Contract"
    override val isConfigured: Boolean = false
    override val licenseNote: String =
        "Android Media3 (Apache-2.0) recommended on-device; server FFmpeg must use LGPL-compliant builds unless GPL distribution obligations are met."
}

// =============================================================================
// 4. Channel Analytics Provider (Zero Fabricated Metrics)
// =============================================================================
sealed interface AnalyticsSnapshot {
    data class Unavailable(val reason: String) : AnalyticsSnapshot
    data class Connected(
        val impressions: Long,
        val engagements: Long,
        val fetchedAtIso: String
    ) : AnalyticsSnapshot
}

interface AnalyticsProvider {
    val isConnected: Boolean
    suspend fun fetchBusinessMetrics(businessId: String): AnalyticsSnapshot
}

class UnconfiguredAnalyticsProvider : AnalyticsProvider {
    override val isConnected: Boolean = false
    override suspend fun fetchBusinessMetrics(businessId: String): AnalyticsSnapshot =
        AnalyticsSnapshot.Unavailable(
            "No social accounts connected. Real impressions, reach, and engagement metrics are unavailable until official channel APIs are integrated in Phase 2."
        )
}

object Phase1IntegrationRegistry {
    val socialAdapters: List<SocialPublishingAdapter> = listOf(
        UnconfiguredSocialPublishingAdapter(CampaignPlatform.INSTAGRAM, "Meta Instagram Graph API"),
        UnconfiguredSocialPublishingAdapter(CampaignPlatform.LINKEDIN, "LinkedIn Marketing / Pages API"),
        UnconfiguredSocialPublishingAdapter(CampaignPlatform.WHATSAPP, "WhatsApp Business Cloud API"),
        UnconfiguredSocialPublishingAdapter(CampaignPlatform.X, "X Official v2 API")
    )

    val remoteStorage: RemoteAssetStorageAdapter = UnconfiguredRemoteAssetStorage()
    val mediaPipeline: MediaPipelineAdapter = UnconfiguredMediaPipelineAdapter()
    val analytics: AnalyticsProvider = UnconfiguredAnalyticsProvider()

    val contractCards: List<IntegrationContractCard> = listOf(
        IntegrationContractCard(
            id = "remote_storage",
            title = "Remote Cloud Asset Storage",
            status = AdapterConnectionStatus.REQUIRES_APPROVAL,
            phase1Summary = "Logos are stored in durable app-private device storage (filesDir). Cross-device sync is unavailable.",
            officialApiOrOssNote = "Replaceable RemoteAssetStorageAdapter ready for Cloudflare R2, S3, MinIO, or Firebase Storage.",
            costOrBlockerNote = "Firebase Cloud Storage requires Blaze billing; external S3/R2 requires bucket setup."
        ),
        IntegrationContractCard(
            id = "social_publishing",
            title = "Official Social Publishing Adapters",
            status = AdapterConnectionStatus.NOT_CONNECTED,
            phase1Summary = "Autonomous publishing is strictly disabled. Approving a draft marks it ready for manual export only.",
            officialApiOrOssNote = "Typed adapters defined for Instagram Graph, LinkedIn Pages, WhatsApp Business Cloud, and X API.",
            costOrBlockerNote = "Requires official platform app review, backend OAuth token vault, and server scheduler worker."
        ),
        IntegrationContractCard(
            id = "reels_media",
            title = "Reels & Media Processing Pipeline",
            status = AdapterConnectionStatus.NOT_CONNECTED,
            phase1Summary = "Phase 1 focuses on deterministic static posters; short-video assembly is defined as a clean boundary.",
            officialApiOrOssNote = "Prefer Apache-2.0 Android Media3 Transformer on-device or LGPL-compliant server FFmpeg worker.",
            costOrBlockerNote = "Server video transcoding requires dedicated compute hosting (Phase 2+)."
        ),
        IntegrationContractCard(
            id = "analytics",
            title = "Channel Analytics & Attribution",
            status = AdapterConnectionStatus.NOT_CONNECTED,
            phase1Summary = "No real channel metrics available yet — zero fabricated KPIs or synthetic engagement charts.",
            officialApiOrOssNote = "AnalyticsProvider interface returns explicit Unavailable state until live channel APIs connect.",
            costOrBlockerNote = "Depends on verified OAuth channel connections and scheduled ingestion backend."
        )
    )
}
