package de.taymaerz.foundlist

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import de.taymaerz.foundlist.util.Prefs
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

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

    /**
     * The welcome and permission dialogs are modal, so the test would be tapping at a
     * covered screen. Mark both as already handled before the activity is created.
     */
    private val skipIntro = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                Prefs.onboarded.value = true
                Prefs.askedNotifications.value = true
                base.evaluate()
            }
        }
    }

    @get:Rule
    val chain: RuleChain = RuleChain
        .outerRule(skipIntro)
        .around(notifications)
        .around(compose)

    /** Waits for the screen, and on timeout reports what was actually on it. */
    private fun awaitToday() {
        runCatching {
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("new-task").fetchSemanticsNodes().isNotEmpty()
            }
        }.onFailure { e ->
            throw AssertionError(
                "No 'new-task' node after 15s (onboarded=${Prefs.onboarded.value}). Tree:\n" +
                    compose.onRoot(useUnmergedTree = true).printToString(),
                e,
            )
        }
    }

    @Test
    fun launchesAndSurvivesRecreation() {
        // "Today" is both the screen title and a bottom tab, so it is not a unique
        // anchor; the floating button is.
        awaitToday()
        compose.onNodeWithTag("new-task").assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        awaitToday()
        compose.onNodeWithTag("new-task").assertIsDisplayed()

        compose.onNodeWithTag("new-task").performClick()
        compose.onNodeWithText("Save").assertIsDisplayed()
    }
}
