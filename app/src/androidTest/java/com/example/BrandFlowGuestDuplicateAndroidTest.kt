package com.example

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class BrandFlowGuestDuplicateAndroidTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun retryingWorkspaceCreationDoesNotSaveAnotherWorkspace() {
        enterGuest()

        createWorkspace("Synthetic Coffee")
        workspaceChips().assertCountEquals(1)
        createWorkspace("synthetic coffee")
        workspaceChips().assertCountEquals(1)
        createWorkspace("Synthetic Textiles")
        workspaceChips().assertCountEquals(2)

        composeRule.onNodeWithTag("sign_out_button").performClick()
        enterGuest()
        workspaceChips().assertCountEquals(2)
        createWorkspace("Synthetic Coffee")
        workspaceChips().assertCountEquals(2)
    }

    private fun enterGuest() {
        composeRule.waitUntil(15_000L) {
            composeRule.onAllNodes(hasTestTag("continue_as_guest_button")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("continue_as_guest_button").performClick()
    }

    private fun createWorkspace(name: String) {
        composeRule.onNodeWithTag("create_workspace_button").performClick()
        composeRule.onNodeWithTag("dialog_biz_name_input").performTextInput(name)
        composeRule.onNodeWithTag("dialog_biz_industry_input").performTextInput("Retail")
        composeRule.onNodeWithTag("dialog_create_workspace_confirm").performClick()
    }

    private fun workspaceChips() = composeRule.onAllNodes(
        SemanticsMatcher("Workspace chip") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("workspace_chip_") == true
        }
    )
}
