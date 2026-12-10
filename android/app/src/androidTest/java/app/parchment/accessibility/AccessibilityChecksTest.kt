package app.parchment.accessibility

import android.content.Intent
import android.content.res.Resources
import android.view.View
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.TouchTargetSizeCheck
import org.hamcrest.Description
import org.hamcrest.TypeSafeMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeAccessibilityValidator
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import app.parchment.MainActivity
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Accessibility Test Framework's checks (speakable names, 48 dp targets, text and image contrast, duplicate
 * names) over the main screens, opened as the app's debug launch options open them. Run once at the default text
 * size and once with `adb shell settings put system font_scale 2.0`.
 */
class AccessibilityChecksTest {
    private fun rule(extras: Intent.() -> Unit): AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity> {
        // A placeholder session gets past sign-in; with no server answering, the shell stays signed in on its cache.
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra("session-token", "accessibility-checks")
            .apply(extras)
        val scenario = ActivityScenarioRule<MainActivity>(intent)
        return AndroidComposeTestRule(scenario) { r -> var activity: MainActivity? = null; r.scenario.onActivity { activity = it }; activity!! }
    }

    private fun check(settleMs: Long = 4_000, extras: Intent.() -> Unit = {}) {
        val compose = rule(extras)
        compose.apply(
            object : org.junit.runners.model.Statement() {
                override fun evaluate() {
                    compose.enableAtfChecks()
                    compose.mainClock.autoAdvance = true
                    Thread.sleep(settleMs)
                    compose.waitForIdle()
                    compose.onRoot().tryPerformAccessibilityChecks()
                    assertEveryClickableNamed(compose)
                }
            },
            org.junit.runner.Description.EMPTY,
        ).evaluate()
    }

    /** Every clickable node has a name: its own description, text or field value, or a merged child's. */
    private fun assertEveryClickableNamed(compose: AndroidComposeTestRule<*, *>) {
        val unnamed = SemanticsMatcher("has no name") { node ->
            node.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.isNullOrEmpty() &&
                node.config.getOrElseNullable(SemanticsProperties.Text) { null }.isNullOrEmpty() &&
                node.config.getOrElseNullable(SemanticsProperties.EditableText) { null }.isNullOrEmpty()
        }
        val nodes = compose.onAllNodes(hasClickAction().and(unnamed)).fetchSemanticsNodes()
        assertTrue("Clickables without a name at ${nodes.map { it.boundsInRoot }}", nodes.isEmpty())
    }

    @Test fun dashboardAtPeek() = check { putExtra("sheet", "peek") }

    @Test fun dashboardAtFull() = check { putExtra("sheet", "full") }

    @Test fun searchResults() = check(settleMs = 8_000) { putExtra("url", "/search?q=coffee") }

    @Test fun place() = check(settleMs = 8_000) { putExtra("url", "/place/coords/35.2271/-80.8431") }

    @Test fun directionsWithResults() = check(settleMs = 10_000) { putExtra("url", "/directions?wp=35.2271,-80.8431&wp=35.2205,-80.8104&mode=walking") }

    @Test fun settingsRoot() = check { putExtra("url", "/settings") }

    @Test fun layersSheet() = check { putExtra("layers", "map") }
}

/**
 * Known false positive: a list row scrolled almost out of view, a pixel or two of it showing at the screen's top or
 * bottom edge, measures as a tiny touch target. Scrolling brings it in at full size.
 */
private val clippedAtScreenEdge = object : TypeSafeMatcher<AccessibilityViewCheckResult>() {
    override fun describeTo(description: Description) {
        description.appendText("a touch target clipped by the screen edge")
    }

    override fun matchesSafely(result: AccessibilityViewCheckResult): Boolean {
        if (result.sourceCheckClass != TouchTargetSizeCheck::class.java) return false
        val bounds = result.element?.boundsInScreen ?: return false
        val screen = Resources.getSystem().displayMetrics.heightPixels
        return bounds.top <= 0 || bounds.bottom >= screen
    }
}

/** Runs the Accessibility Test Framework's latest checks on every accessibility check, failing on errors. */
fun AndroidComposeTestRule<*, *>.enableAtfChecks() {
    val validator = AccessibilityValidator()
        .setRunChecksFromRootView(true)
        .setThrowExceptionFor(AccessibilityCheckResultType.ERROR)
        .setSuppressingResultMatcher(clippedAtScreenEdge)
    setComposeAccessibilityValidator(
        object : ComposeAccessibilityValidator {
            override fun check(view: View) = validator.check(view)
        },
    )
}
