package com.example

import com.example.brandflow.domain.ai.AiCampaignBrief
import com.example.brandflow.domain.ai.AiDraftValidator
import com.example.brandflow.domain.ai.AiModelConfig
import com.example.brandflow.domain.ai.BrandClaimGuard
import com.example.brandflow.domain.ai.ClaimGuardResult
import com.example.brandflow.domain.ai.GeneratedCampaignDraft
import com.example.brandflow.domain.approval.ApprovalStateMachine
import com.example.brandflow.domain.approval.ConcurrencyValidationResult
import com.example.brandflow.domain.approval.StaleDraftVersionException
import com.example.brandflow.domain.approval.TransitionValidationResult
import com.example.brandflow.domain.festival.FestivalCatalog
import com.example.brandflow.domain.model.AuditAction
import com.example.brandflow.domain.model.BrandAssetRef
import com.example.brandflow.domain.model.BrandGuideline
import com.example.brandflow.domain.model.CampaignPlatform
import com.example.brandflow.domain.model.DraftStatus
import com.example.brandflow.domain.model.FestivalDateType
import com.example.brandflow.domain.model.FestivalVerificationStatus
import com.example.brandflow.data.repository.DraftContentEditInput
import com.example.brandflow.data.repository.GuestBrandFlowStore
import com.example.brandflow.domain.model.AuditTrustOrigin
import com.example.brandflow.domain.model.AutomationMode
import com.example.brandflow.domain.model.PosterTemplateId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandFlowDomainUnitTest {

    private val sampleGuideline = BrandGuideline(
        ownerUid = "owner_1",
        businessId = "biz_1",
        tagline = "Small-batch Nilgiri roasts crafted daily",
        voiceTone = "Warm editorial craftsmanship",
        targetAudience = "Specialty coffee drinkers",
        contactLine = "hello@kovaicraft.example | +91 98400 12345",
        bannedPhrases = listOf("guaranteed", "cheapest")
    )

    private fun sampleBrief(
        goal: String = "Announce our weekend harvest tasting session",
        explicitOffer: String = ""
    ) = AiCampaignBrief(
        clientRequestId = "req_001",
        businessName = "Kovai Craft Roasters",
        industry = "Specialty Coffee",
        region = "IN-TN",
        guideline = sampleGuideline,
        platform = CampaignPlatform.INSTAGRAM,
        campaignGoal = goal,
        explicitOfferText = explicitOffer
    )

    private fun sampleDraft(
        title: String = "Weekend Harvest Tasting",
        headline: String = "Fresh Nilgiri Roast Pouring This Weekend",
        caption: String = "Join us at the roastery for freshly roasted small-batch filter coffee.",
        ctaText: String = "Visit our roastery",
        hashtags: List<String> = listOf("#NilgiriCoffee", "#KovaiCraft")
    ) = GeneratedCampaignDraft(
        title = title,
        headline = headline,
        caption = caption,
        ctaText = ctaText,
        hashtags = hashtags,
        visualDirectionNote = "Editorial Frame",
        providerModelUsed = AiModelConfig.DEFAULT_PRIMARY_MODEL,
        usedFallbackModel = false
    )

    // -------------------------------------------------------------------------
    // 1. Approval State Machine & Universal Draft Concurrency
    // -------------------------------------------------------------------------

    @Test
    fun `approval workflow enforces valid state transitions and never enables auto publish`() {
        assertFalse(ApprovalStateMachine.AUTONOMOUS_PUBLISHING_SIDE_EFFECT_ENABLED)

        // Valid transitions
        assertEquals(
            TransitionValidationResult.Allowed(AuditAction.DRAFT_SUBMITTED),
            ApprovalStateMachine.validateTransition(DraftStatus.DRAFT, DraftStatus.PENDING_APPROVAL)
        )
        assertEquals(
            TransitionValidationResult.Allowed(AuditAction.DRAFT_APPROVED),
            ApprovalStateMachine.validateTransition(DraftStatus.PENDING_APPROVAL, DraftStatus.APPROVED)
        )
        assertEquals(
            TransitionValidationResult.Allowed(AuditAction.DRAFT_CHANGES_REQUESTED),
            ApprovalStateMachine.validateTransition(DraftStatus.PENDING_APPROVAL, DraftStatus.CHANGES_REQUESTED)
        )
        assertEquals(
            TransitionValidationResult.Allowed(AuditAction.DRAFT_REOPENED),
            ApprovalStateMachine.validateTransition(DraftStatus.APPROVED, DraftStatus.CHANGES_REQUESTED)
        )

        // Unauthorized skips
        assertTrue(
            ApprovalStateMachine.validateTransition(DraftStatus.DRAFT, DraftStatus.APPROVED)
                is TransitionValidationResult.Rejected
        )
        assertTrue(
            ApprovalStateMachine.validateTransition(DraftStatus.CHANGES_REQUESTED, DraftStatus.APPROVED)
                is TransitionValidationResult.Rejected
        )
        assertTrue(
            ApprovalStateMachine.validateTransition(DraftStatus.APPROVED, DraftStatus.PENDING_APPROVAL)
                is TransitionValidationResult.Rejected
        )
    }

    @Test
    fun `universal draft concurrency rejects stale edits and locks review or approved edits`() {
        // Matching version in editable state increments version by 1
        val ok = ApprovalStateMachine.validateContentEdit(
            currentStatus = DraftStatus.DRAFT,
            expectedVersion = 2L,
            actualVersion = 2L
        )
        assertEquals(3L, ok.getOrThrow())

        // Stale concurrent edit fails with StaleDraftVersionException
        val staleEdit = ApprovalStateMachine.validateContentEdit(
            currentStatus = DraftStatus.DRAFT,
            expectedVersion = 2L,
            actualVersion = 3L
        )
        assertTrue(staleEdit.isFailure)
        assertTrue(staleEdit.exceptionOrNull() is StaleDraftVersionException)

        // Content edits are forbidden while PENDING_APPROVAL or APPROVED
        assertTrue(
            ApprovalStateMachine.validateContentEdit(DraftStatus.PENDING_APPROVAL, 3L, 3L).isFailure
        )
        assertTrue(
            ApprovalStateMachine.validateContentEdit(DraftStatus.APPROVED, 4L, 4L).isFailure
        )
        assertFalse(ApprovalStateMachine.canDeleteDraft(DraftStatus.APPROVED))
        assertFalse(ApprovalStateMachine.canDeleteDraft(DraftStatus.PENDING_APPROVAL))

        // Stale approval version check fails
        val staleApproval = ApprovalStateMachine.validateExpectedVersion(expectedVersion = 2L, actualVersion = 3L)
        assertTrue(staleApproval is ConcurrencyValidationResult.StaleVersion)
    }

    // -------------------------------------------------------------------------
    // 2. BrandClaimGuard Anti-Fabrication Tests
    // -------------------------------------------------------------------------

    @Test
    fun `brand claim guard passes grounded copy using verified contact details`() {
        val draft = sampleDraft(
            caption = "Fresh single-origin roasts are ready. Reach us at hello@kovaicraft.example or +91 98400 12345."
        )
        assertEquals(ClaimGuardResult.Passed, BrandClaimGuard.validate(draft, sampleBrief()))
    }

    @Test
    fun `brand claim guard blocks invented prices discounts promos banned phrases and fake contacts`() {
        val fabricatedDraft = sampleDraft(
            headline = "Cheapest Coffee — Flat 35% Off Today!",
            caption = "Get our signature blend for ₹299 with free shipping! Call +91 99999 88888 or email promo@fake-coffee.com at https://fake-coffee.com."
        )
        val result = BrandClaimGuard.validate(fabricatedDraft, sampleBrief())
        assertTrue(result is ClaimGuardResult.Blocked)
        val violations = (result as ClaimGuardResult.Blocked).violations
        assertTrue(violations.any { it.contains("cheapest", ignoreCase = true) })
        assertTrue(violations.any { it.contains("299") })
        assertTrue(violations.any { it.contains("35%") })
        assertTrue(violations.any { it.contains("free shipping", ignoreCase = true) })
        assertTrue(violations.any { it.contains("promo@fake-coffee.com") })
        assertTrue(violations.any { it.contains("fake-coffee.com") })
        assertTrue(violations.any { it.contains("99999") })
    }

    @Test
    fun `brand claim guard rejects partial and unapproved percentages`() {
        val offer = sampleBrief(explicitOffer = "Special: 25% off")
        assertTrue(BrandClaimGuard.validate(sampleDraft(caption = "Save 5% off"), offer) is ClaimGuardResult.Blocked)
        assertTrue(BrandClaimGuard.validate(sampleDraft(caption = "Save 90%"), sampleBrief()) is ClaimGuardResult.Blocked)
        assertTrue(BrandClaimGuard.validate(sampleDraft(caption = "Save 5% off"), sampleBrief(explicitOffer = "12.5% off")) is ClaimGuardResult.Blocked)
        assertEquals(ClaimGuardResult.Passed, BrandClaimGuard.validate(sampleDraft(caption = "Save 25%"), offer))
        assertEquals(ClaimGuardResult.Passed, BrandClaimGuard.validate(sampleDraft(caption = "Save 12.5% off"), sampleBrief(explicitOffer = "12.5 % off")))
    }

    @Test
    fun `brand claim guard requires complete authorized currency and amount`() {
        val offer = sampleBrief(explicitOffer = "Introductory offer Rs. 1,499.00")
        assertTrue(BrandClaimGuard.validate(sampleDraft(caption = "Only ₹499"), offer) is ClaimGuardResult.Blocked)
        assertTrue(BrandClaimGuard.validate(sampleDraft(caption = "Only $1499"), sampleBrief(explicitOffer = "₹1499")) is ClaimGuardResult.Blocked)
        assertTrue(BrandClaimGuard.validate(sampleDraft(caption = "Only ₹149.90"), offer) is ClaimGuardResult.Blocked)
        assertTrue(BrandClaimGuard.validate(sampleDraft(caption = "Only ₹1499"), sampleBrief(explicitOffer = "Reach 1499 customers")) is ClaimGuardResult.Blocked)
        assertEquals(ClaimGuardResult.Passed, BrandClaimGuard.validate(sampleDraft(caption = "Only ₹1499"), offer))
        assertEquals(ClaimGuardResult.Passed, BrandClaimGuard.validate(sampleDraft(caption = "Only INR 1,499"), offer))
    }

    @Test
    fun `brand claim guard permits explicit user-supplied price and discount`() {
        val briefWithOffer = sampleBrief(explicitOffer = "Introductory tasting box ₹499 (15% off)")
        val groundedOfferDraft = sampleDraft(
            caption = "Explore our introductory tasting box at ₹499 with 15% off this weekend."
        )
        assertEquals(ClaimGuardResult.Passed, BrandClaimGuard.validate(groundedOfferDraft, briefWithOffer))
    }

    // -------------------------------------------------------------------------
    // 3. Festival Intelligence & Safety Gates
    // -------------------------------------------------------------------------

    @Test
    fun `festival catalog separates fixed from variable lunar dates and blocks unverified auto publish`() {
        val fixedEvents = FestivalCatalog.curatedEvents.filter {
            it.dateTypeEnum() == FestivalDateType.FIXED_DATE
        }
        val lunarEvents = FestivalCatalog.curatedEvents.filter {
            it.dateTypeEnum() == FestivalDateType.VARIABLE_LUNAR_REGIONAL
        }
        assertTrue(fixedEvents.isNotEmpty())
        assertTrue(lunarEvents.isNotEmpty())

        FestivalCatalog.curatedEvents.forEach { event ->
            assertTrue(event.country.isNotBlank())
            assertTrue(event.language.isNotBlank())
            assertTrue(event.dateSource.isNotBlank())
            assertTrue(event.businessRelevance.isNotBlank())
            assertFalse(FestivalCatalog.isEligibleForFutureAutoPublish(event))
        }

        val unverified = FestivalCatalog.curatedEvents.filter {
            it.verificationStatusEnum() == FestivalVerificationStatus.UNVERIFIED_NEEDS_REVIEW
        }
        assertTrue(unverified.isNotEmpty())
        unverified.forEach { event ->
            assertTrue(FestivalCatalog.requiresManualDateVerification(event))
        }
    }

    // -------------------------------------------------------------------------
    // 4. Asset Reference Boundary & Draft Field Validation
    // -------------------------------------------------------------------------

    @Test(expected = IllegalArgumentException::class)
    fun `remote cloud asset rejects android content picker uri`() {
        BrandAssetRef.RemoteCloudAsset(
            assetId = "content://media/picker/0/123",
            provider = "cloudflare_r2",
            objectKey = "tenants/biz_1/logo.png",
            checksumSha256 = "abc"
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `remote cloud asset rejects local file uri`() {
        BrandAssetRef.RemoteCloudAsset(
            assetId = "asset_01",
            provider = "cloudflare_r2",
            objectKey = "file:///data/user/0/app/files/logo.png",
            checksumSha256 = "abc"
        )
    }

    @Test
    fun `ai draft validator normalizes hashtags and validates lengths`() {
        val tags = AiDraftValidator.normalizeHashtags(listOf("coffee", "#Coffee", "Small Batch", ""))
        assertEquals(listOf("#coffee", "#SmallBatch"), tags)
        assertTrue(AiDraftValidator.validateStructuredFields(sampleDraft()).isEmpty())
    }

    // -------------------------------------------------------------------------
    // 5. Guest Store (Zero Firestore Calls; persistence tested separately with Robolectric)
    // -------------------------------------------------------------------------

    @Test
    fun `guest store supports workspaces idempotent drafts optimistic concurrency and approval transitions`() = runBlocking {
        val guestUid = "guest_session_test"
        val store = GuestBrandFlowStore(guestUid)

        val businessId = store.createBusiness(
            name = "Guest Coffee Studio",
            industry = "Specialty Coffee",
            region = "IN-TN",
            automationMode = AutomationMode.APPROVAL_REQUIRED
        ).getOrThrow()

        val businesses = store.observeBusinesses(guestUid).first()
        assertEquals(1, businesses.size)
        assertEquals("Guest Coffee Studio", businesses.first().name)

        // Idempotent draft creation returns the same draft ID for duplicate clientRequestId
        val draftId1 = store.createDraftIdempotent(
            businessId = businessId,
            clientRequestId = "req_guest_1",
            title = "Guest Launch",
            platform = CampaignPlatform.INSTAGRAM,
            headline = "Fresh Roasts Ready",
            caption = "Crafted daily in small batches.",
            ctaText = "Visit Studio",
            hashtags = listOf("#GuestCoffee"),
            posterTemplateId = PosterTemplateId.EDITORIAL_FRAME,
            providerModel = AiModelConfig.DEFAULT_PRIMARY_MODEL,
            explicitOfferText = "",
            festivalId = null
        ).getOrThrow()

        val draftId2 = store.createDraftIdempotent(
            businessId = businessId,
            clientRequestId = "req_guest_1",
            title = "Guest Launch",
            platform = CampaignPlatform.INSTAGRAM,
            headline = "Fresh Roasts Ready",
            caption = "Crafted daily in small batches.",
            ctaText = "Visit Studio",
            hashtags = listOf("#GuestCoffee"),
            posterTemplateId = PosterTemplateId.EDITORIAL_FRAME,
            providerModel = AiModelConfig.DEFAULT_PRIMARY_MODEL,
            explicitOfferText = "",
            festivalId = null
        ).getOrThrow()
        assertEquals(draftId1, draftId2)

        // Versioned edit succeeds on v1 -> v2, rejects stale v1
        val v2 = store.editDraftContent(
            businessId = businessId,
            input = DraftContentEditInput(
                draftId = draftId1,
                expectedVersion = 1L,
                title = "Guest Launch Updated",
                platform = CampaignPlatform.INSTAGRAM,
                headline = "Fresh Morning Roasts",
                caption = "Crafted daily in small batches for our neighborhood.",
                ctaText = "Stop By",
                hashtags = listOf("#GuestCoffee"),
                posterTemplateId = PosterTemplateId.FESTIVAL_RIBBON
            )
        ).getOrThrow()
        assertEquals(2L, v2)

        val staleEdit = store.editDraftContent(
            businessId = businessId,
            input = DraftContentEditInput(
                draftId = draftId1,
                expectedVersion = 1L,
                title = "Stale Edit",
                platform = CampaignPlatform.INSTAGRAM,
                headline = "Stale",
                caption = "Should fail",
                ctaText = "No",
                hashtags = emptyList(),
                posterTemplateId = PosterTemplateId.EDITORIAL_FRAME
            )
        )
        assertTrue(staleEdit.isFailure)
        assertTrue(staleEdit.exceptionOrNull() is StaleDraftVersionException)

        // Submit v2 -> v3, then approve v3 -> v4
        val v3 = store.transitionDraftStatus(businessId, draftId1, 2L, DraftStatus.PENDING_APPROVAL).getOrThrow()
        assertEquals(3L, v3)
        val v4 = store.transitionDraftStatus(businessId, draftId1, 3L, DraftStatus.APPROVED, "Looks clean").getOrThrow()
        assertEquals(4L, v4)

        val drafts = store.observeDrafts(guestUid, businessId).first()
        assertEquals(DraftStatus.APPROVED.name, drafts.first().status)
        assertEquals(4L, drafts.first().version)

        val audits = store.observeAuditLogs(guestUid, businessId).first()
        assertTrue(audits.isNotEmpty())
        assertTrue(audits.all { it.trustOrigin == AuditTrustOrigin.CLIENT_APPEND_ONLY.name })
    }
}
