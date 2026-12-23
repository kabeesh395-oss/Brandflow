package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.brandflow.data.ai.FirebaseAiContentProvider
import com.example.brandflow.data.ai.StructuredAiModelInvoker
import com.example.brandflow.data.repository.GuestBrandFlowStore
import com.example.brandflow.data.storage.LocalBrandAssetStore
import com.example.brandflow.domain.ai.AiCampaignBrief
import com.example.brandflow.domain.ai.AiFailureReason
import com.example.brandflow.domain.ai.AiModelConfig
import com.example.brandflow.domain.ai.AiResult
import com.example.brandflow.domain.model.BrandGuideline
import com.example.brandflow.domain.model.AutomationMode
import com.example.brandflow.domain.model.CampaignPlatform
import com.example.brandflow.domain.model.PosterTemplateId
import com.example.brandflow.domain.poster.DeterministicPosterRenderer
import com.example.brandflow.domain.poster.PosterAspectRatio
import com.example.brandflow.domain.poster.PosterSpec
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrandFlowIntegrationRobolectricTest {

    @Test
    fun `guest workspace restores from app private storage after recreating store`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val guestId = "guest_persistence_test"
        context.getSharedPreferences("brandflow_local_guest", Context.MODE_PRIVATE).edit().clear().commit()

        val firstStore = GuestBrandFlowStore(guestId, context)
        val businessId = firstStore.createBusiness(
            name = "Kovai Craft Roasters",
            industry = "Specialty Coffee",
            region = "IN-TN",
            automationMode = AutomationMode.APPROVAL_REQUIRED
        ).getOrThrow()
        firstStore.saveBrandGuideline(
            businessId = businessId,
            tagline = "Small batch, freshly roasted",
            voiceTone = "Warm and local",
            targetAudience = "Coffee lovers nearby",
            primaryColorHex = "#123456",
            accentColorHex = "#654321",
            contactLine = "",
            bannedPhrases = emptyList()
        ).getOrThrow()

        val restoredStore = GuestBrandFlowStore(guestId, context)
        val repeatedId = restoredStore.createBusiness(
            name = "kovai craft roasters",
            industry = "specialty coffee",
            region = "in-tn",
            automationMode = AutomationMode.MANUAL
        ).getOrThrow()
        assertEquals(businessId, repeatedId)
        assertEquals("Kovai Craft Roasters", restoredStore.observeBusinesses(guestId).first().single().name)
        assertEquals(
            "Warm and local",
            restoredStore.observeBrandGuideline(guestId, businessId).first()?.voiceTone
        )
        context.getSharedPreferences("brandflow_local_guest", Context.MODE_PRIVATE).edit().clear().commit()
        Unit
    }

    private val testGuideline = BrandGuideline(
        ownerUid = "uid_1",
        businessId = "biz_alpha",
        tagline = "Small-batch roasts",
        voiceTone = "Warm editorial",
        contactLine = "hello@kovaicraft.example",
        bannedPhrases = listOf("guaranteed")
    )

    private val testBrief = AiCampaignBrief(
        clientRequestId = "req_100",
        businessName = "Kovai Craft Roasters",
        industry = "Specialty Coffee",
        region = "IN-TN",
        guideline = testGuideline,
        platform = CampaignPlatform.INSTAGRAM,
        campaignGoal = "Invite local coffee lovers to our Saturday cupping session"
    )

    private val validJsonResponse = """
        {
          "title": "Saturday Cupping Invite",
          "headline": "Taste Fresh Harvest Roasts This Saturday",
          "caption": "Join our roasters for an editorial tasting of small-batch Nilgiri beans. Questions? Write hello@kovaicraft.example.",
          "ctaText": "Reserve Your Spot",
          "hashtags": ["SpecialtyCoffee", "#KovaiCraft"],
          "visualDirectionNote": "Use Editorial Frame with warm spacing."
        }
    """.trimIndent()

    // -------------------------------------------------------------------------
    // 1. FirebaseAiContentProvider: Bounded Single Fallback & Guardrails
    // -------------------------------------------------------------------------

    @Test
    fun `ai provider invokes single fallback on transient 503 error and never loops`() = runBlocking {
        val invokedModels = mutableListOf<String>()
        val invoker = StructuredAiModelInvoker { modelName, _, _, _ ->
            invokedModels += modelName
            if (invokedModels.size == 1) {
                throw RuntimeException("HTTP 503 Service Unavailable - overloaded")
            }
            validJsonResponse
        }

        val provider = FirebaseAiContentProvider(customInvoker = invoker)
        val result = provider.generateCampaignDraft(testBrief)

        assertEquals(
            listOf(AiModelConfig.DEFAULT_PRIMARY_MODEL, AiModelConfig.DEFAULT_FALLBACK_MODEL),
            invokedModels
        )
        assertTrue(result is AiResult.Success)
        val draft = (result as AiResult.Success).draft
        assertEquals(AiModelConfig.DEFAULT_FALLBACK_MODEL, draft.providerModelUsed)
        assertTrue(draft.usedFallbackModel)
    }

    @Test
    fun `ai provider does not fallback on HTTP 403 App Check failure`() = runBlocking {
        var calls = 0
        val invoker = StructuredAiModelInvoker { _, _, _, _ ->
            calls++
            throw RuntimeException("HTTP 403 Forbidden: Firebase App Check token invalid")
        }

        val provider = FirebaseAiContentProvider(customInvoker = invoker)
        val result = provider.generateCampaignDraft(testBrief)

        assertEquals(1, calls)
        assertTrue(result is AiResult.Failure)
        val failure = result as AiResult.Failure
        assertEquals(AiFailureReason.APP_CHECK_OR_AUTH, failure.reason)
        assertFalse(failure.retryable)
    }

    @Test
    fun `ai provider rejects malformed json without fabricating fallback success`() = runBlocking {
        val invoker = StructuredAiModelInvoker { _, _, _, _ ->
            """{"title": "Truncated JSON without closing brace"""
        }
        val provider = FirebaseAiContentProvider(customInvoker = invoker)
        val result = provider.generateCampaignDraft(testBrief)

        assertTrue(result is AiResult.Failure)
        assertEquals(AiFailureReason.MALFORMED_OUTPUT, (result as AiResult.Failure).reason)
    }

    @Test
    fun `ai provider surfaces quota exceeded after bounded primary and fallback fail`() = runBlocking {
        var calls = 0
        val invoker = StructuredAiModelInvoker { _, _, _, _ ->
            calls++
            throw RuntimeException("HTTP 429 RESOURCE_EXHAUSTED quota exceeded")
        }
        val provider = FirebaseAiContentProvider(customInvoker = invoker)
        val result = provider.generateCampaignDraft(testBrief)

        assertEquals(2, calls) // Exactly 1 primary + 1 fallback, no retry loops
        assertTrue(result is AiResult.Failure)
        assertEquals(AiFailureReason.QUOTA_EXCEEDED, (result as AiResult.Failure).reason)
    }

    @Test
    fun `ai provider blocks invented discount even when JSON schema is valid`() = runBlocking {
        val invoker = StructuredAiModelInvoker { _, _, _, _ ->
            """
            {
              "title": "Weekend Promo",
              "headline": "Flat 40% Off All Roasts",
              "caption": "Order now for ₹199 with guaranteed lowest price!",
              "ctaText": "Shop Now",
              "hashtags": ["#Coffee"],
              "visualDirectionNote": "Bold"
            }
            """.trimIndent()
        }
        val provider = FirebaseAiContentProvider(customInvoker = invoker)
        val result = provider.generateCampaignDraft(testBrief)

        assertTrue(result is AiResult.Failure)
        val failure = result as AiResult.Failure
        assertEquals(AiFailureReason.CLAIM_VIOLATION, failure.reason)
        assertTrue(failure.violations.isNotEmpty())
    }

    // -------------------------------------------------------------------------
    // 2. LocalBrandAssetStore: Durable filesDir Storage & Failure Handling
    // -------------------------------------------------------------------------

    @Test
    fun `local brand asset store persists logos in durable filesDir and protects against bad imports`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalBrandAssetStore(context)
        val bizId = "biz_durable_test"
        store.deleteBusinessAssets(bizId)

        val pngBytes = createSamplePngBytes(64, 64, 0xFF242B6E.toInt())
        val firstImport = store.importImageBytes(bizId, pngBytes)
        assertTrue(firstImport.isSuccess)
        val savedAsset = firstImport.getOrThrow()

        // Must reside under app-private filesDir, NEVER disposable cacheDir
        assertTrue(savedAsset.file.absolutePath.startsWith(context.filesDir.absolutePath))
        assertFalse(savedAsset.file.absolutePath.startsWith(context.cacheDir.absolutePath))
        assertTrue(savedAsset.existsOnDevice())
        assertNotNull(store.loadLogoBitmap(bizId))

        // Corrupted / non-image import fails cleanly AND preserves existing valid logo
        val badImport = store.importImageBytes(bizId, "not-an-image".toByteArray())
        assertTrue(badImport.isFailure)
        assertNotNull(store.getLogoAsset(bizId))
        assertEquals(savedAsset.checksumSha256, store.getLogoAsset(bizId)?.checksumSha256)

        // Missing file after external deletion returns null gracefully
        assertTrue(savedAsset.file.delete())
        assertNull(store.getLogoAsset(bizId))
        assertNull(store.loadLogoBitmap(bizId))

        // Orphaned asset reconciliation cleans deleted workspaces only
        val orphanId = "biz_deleted_orphan"
        assertTrue(store.importImageBytes(bizId, pngBytes).isSuccess)
        assertTrue(store.importImageBytes(orphanId, pngBytes).isSuccess)
        val removedCount = store.reconcileOrphanedAssets(activeBusinessIds = setOf(bizId))
        assertTrue(removedCount >= 1)
        assertNotNull(store.getLogoAsset(bizId))
        assertNull(store.getLogoAsset(orphanId))

        store.deleteBusinessAssets(bizId)
    }

    // -------------------------------------------------------------------------
    // 3. DeterministicPosterRenderer: Multi-Template Rendering & Temp Cache Export
    // -------------------------------------------------------------------------

    @Test
    fun `deterministic poster renderer renders all templates and exports png to temp cacheDir`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logoBitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)

        PosterTemplateId.entries.forEach { template ->
            PosterAspectRatio.entries.forEach { aspect ->
                val spec = PosterSpec(
                    businessName = "Kovai Craft Roasters",
                    tagline = "Small-batch Nilgiri roasts",
                    headline = "Harvest Season Tasting",
                    bodySnippet = "Freshly roasted beans poured every weekend.",
                    ctaText = "Visit Roastery",
                    explicitOfferText = "Tasting Flight",
                    contactLine = "hello@kovaicraft.example",
                    primaryColorHex = "#242B6E",
                    accentColorHex = "#E25845",
                    templateId = template,
                    aspectRatio = aspect
                )
                val rendered = DeterministicPosterRenderer.renderBitmap(spec, logoBitmap)
                assertEquals(aspect.widthPx, rendered.width)
                assertEquals(aspect.heightPx, rendered.height)

                if (template == PosterTemplateId.EDITORIAL_FRAME && aspect == PosterAspectRatio.SQUARE_1_1) {
                    val exportFile = DeterministicPosterRenderer.exportToTempCache(
                        cacheDir = context.cacheDir,
                        bitmap = rendered,
                        filenamePrefix = "test_poster"
                    )
                    assertTrue(exportFile.exists() && exportFile.length() > 0L)
                    assertTrue(exportFile.absolutePath.startsWith(File(context.cacheDir, "poster_exports").absolutePath))
                }
                rendered.recycle()
            }
        }
        logoBitmap.recycle()
    }

    private fun createSamplePngBytes(width: Int, height: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray()
        }
    }
}
