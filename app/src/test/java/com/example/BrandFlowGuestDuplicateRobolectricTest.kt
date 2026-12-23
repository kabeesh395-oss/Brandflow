package com.example

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.brandflow.ui.BrandFlowApp
import com.example.ui.theme.BrandFlowTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrandFlowGuestDuplicateRobolectricTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun retryingWorkspaceCreationDoesNotSaveAnotherWorkspace() {
        composeRule.setContent { BrandFlowTheme { BrandFlowApp(firebaseAuth = null) } }
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.onNodeWithTag("continue_as_guest_button").performClick()

        createWorkspace("Synthetic Coffee")
        workspaceChips().assertCountEquals(1)
        createWorkspace("synthetic coffee")
        workspaceChips().assertCountEquals(1)
        createWorkspace("Synthetic Textiles")
        workspaceChips().assertCountEquals(2)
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
