package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.brandflow.domain.festival.FestivalCatalog
import com.example.brandflow.domain.model.AuditAction
import com.example.brandflow.domain.model.AuditLogEntry
import com.example.brandflow.domain.model.AuditTrustOrigin
import com.example.brandflow.domain.model.AutomationMode
import com.example.brandflow.domain.model.BrandGuideline
import com.example.brandflow.domain.model.BusinessWorkspace
import com.example.brandflow.domain.model.CampaignDraft
import com.example.brandflow.domain.model.CampaignPlatform
import com.example.brandflow.domain.model.DraftStatus
import com.example.brandflow.ui.BrandFlowApp
import com.example.brandflow.ui.StreamState
import com.example.brandflow.ui.screens.ApprovalsAuditScreen
import com.example.brandflow.ui.screens.FestivalCalendarScreen
import com.example.brandflow.ui.screens.WorkspacesBrandScreen
import com.example.ui.theme.BrandFlowTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrandFlowUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleBusiness = BusinessWorkspace(
        id = "biz_alpha",
        ownerUid = "owner_1",
        name = "Kovai Craft Roasters",
        industry = "Specialty Coffee",
        region = "IN-TN",
        automationMode = AutomationMode.APPROVAL_REQUIRED.name
    )

    @Test
    fun `workspaces screen displays active workspace brand memory and honest local logo notice`() {
        composeRule.setContent {
            BrandFlowTheme {
                WorkspacesBrandScreen(
                    businessesState = StreamState.Success(listOf(sampleBusiness)),
                    activeBusiness = sampleBusiness,
                    guidelineState = StreamState.Success(
                        BrandGuideline(
                            ownerUid = "owner_1",
                            businessId = "biz_alpha",
                            tagline = "Small-batch roasts",
                            voiceTone = "Warm editorial"
                        )
                    ),
                    localLogoAsset = null,
                    localLogoBitmap = null,
                    isSaving = false,
                    onSelectBusiness = {},
                    onCreateBusiness = { _, _, _, _ -> },
                    onUpdateAutomationMode = {},
                    onSaveBrandGuideline = { _, _, _, _, _, _, _ -> },
                    onLogoPicked = {},
                    onRemoveLogo = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Business Workspaces").assertIsDisplayed()
        composeRule.onNodeWithTag("workspace_chip_biz_alpha").assertIsDisplayed()
        composeRule.onNodeWithText("Brand Memory — Kovai Craft Roasters").assertExists()
        composeRule.onNodeWithTag("pick_logo_button").assertExists()
    }

    @Test
    fun `festival calendar filters fixed versus variable lunar dates`() {
        composeRule.setContent {
            BrandFlowTheme {
                FestivalCalendarScreen(
                    activeBusiness = sampleBusiness,
                    events = FestivalCatalog.curatedEvents,
                    onDraftInStudio = {},
                    onCreateCustomEvent = { _, _, _, _, _, _, _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Festival & Marketing Calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_filter_lunar_regional").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Thai Pongal / Makar Sankranti").assertExists()
    }

    @Test
    fun `approvals screen displays draft version badge and client append only trust notice`() {
        val draft = CampaignDraft(
            id = "draft_1",
            ownerUid = "owner_1",
            businessId = "biz_alpha",
            clientRequestId = "req_1",
            title = "Pongal Roast Launch",
            platformTarget = CampaignPlatform.INSTAGRAM.name,
            headline = "Celebrate Pongal With Fresh Roasts",
            caption = "Small-batch beans crafted for the harvest season.",
            ctaText = "Visit Roastery",
            status = DraftStatus.PENDING_APPROVAL.name,
            version = 3L,
            providerModel = "gemini-4-hydrogen"
        )
        val audit = AuditLogEntry(
            id = "audit_1",
            ownerUid = "owner_1",
            businessId = "biz_alpha",
            actorUid = "owner_1",
            trustOrigin = AuditTrustOrigin.CLIENT_APPEND_ONLY.name,
            action = AuditAction.DRAFT_SUBMITTED.name,
            targetType = "DRAFT",
            targetId = "draft_1",
            draftVersion = 3L,
            summary = "Submitted draft v3 for review"
        )

        composeRule.setContent {
            BrandFlowTheme {
                ApprovalsAuditScreen(
                    activeBusiness = sampleBusiness,
                    draftsState = StreamState.Success(listOf(draft)),
                    auditLogsState = StreamState.Success(listOf(audit)),
                    isSaving = false,
                    onEditDraft = {},
                    onTransitionDraft = { _, _, _ -> },
                    onOpenInPoster = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("PENDING APPROVAL • v3").assertExists()
        composeRule.onNodeWithTag("transition_draft_1_approved").assertExists()

        // Switch to Client Activity Log tab and verify honest trust boundary notice
        composeRule.onNodeWithTag("approvals_audit_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("CLIENT_APPEND_ONLY").assertExists()
        composeRule.onNodeWithText("Submitted draft v3 for review").assertExists()
    }

    @Test
    fun `intro screen transitions cleanly to uncluttered google and guest login screen`() {
        var guestClicked = false
        composeRule.setContent {
            BrandFlowTheme {
                com.example.brandflow.ui.screens.AuthScreen(
                    onAuthSuccess = {},
                    onContinueAsGuest = { guestClicked = true },
                    enableAutoSignIn = false,
                    introDurationMs = 5_000L
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("intro_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("intro_screen").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("login_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
        composeRule.onNodeWithTag("continue_as_guest_button").assertIsDisplayed()
        composeRule.onNodeWithText("PHASE 1").assertDoesNotExist()
        composeRule.onNodeWithText("BRANDFLOW® GUIDELINES").assertDoesNotExist()

        composeRule.onNodeWithTag("continue_as_guest_button").performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertTrue(guestClicked)
    }

    @Test
    fun `login screen offers guest mode when firebase is not configured`() {
        composeRule.setContent {
            BrandFlowTheme {
                com.example.brandflow.ui.screens.AuthScreen(
                    onAuthSuccess = {},
                    onContinueAsGuest = {},
                    googleSignInEnabled = false,
                    enableAutoSignIn = false,
                    introDurationMs = 0L
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Firebase sign-in is not configured in this build. Continue as guest to try local workflows.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").assertDoesNotExist()
        composeRule.onNodeWithTag("continue_as_guest_button").assertIsDisplayed()
    }

    @Test
    fun `app explains unavailable Google sign in and still opens the guest workspace without Firebase`() {
        composeRule.setContent {
            BrandFlowTheme {
                BrandFlowApp(firebaseAuth = null)
            }
        }
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Firebase sign-in is not configured in this build. Continue as guest to try local workflows.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").assertDoesNotExist()
        composeRule.onNodeWithTag("continue_as_guest_button").performClick()
        composeRule.onNodeWithText("LOCAL WORKSPACE • THIS DEVICE").assertIsDisplayed()
    }

}
