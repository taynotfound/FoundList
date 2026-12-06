package de.taymaerz.foundlist

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * The one test that runs on a real Android runtime rather than Robolectric: it proves
 * the app starts, the navigation graph resolves and the process survives a
 * configuration change. Unit tests cover the logic; this covers "does it open".
 */
@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    private val notifications: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(notifications).around(compose)

    @Test
    fun launchesAndSurvivesRecreation() {
        // a first install shows the one-time welcome card
        if (compose.onAllNodesWithText("Got it").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Got it").performClick()
        }

        // "Today" is both the screen title and a bottom tab, so it is not a unique
        // anchor; the floating button is.
        compose.onNodeWithText("New task").assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("New task").assertIsDisplayed()

        compose.onNodeWithText("New task").performClick()
        compose.onNodeWithText("Save").assertIsDisplayed()
    }
}
