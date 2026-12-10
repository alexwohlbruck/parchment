package app.parchment.accessibility

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Guards [AccessibilityChecksTest] against passing vacuously: the same checks must fail an unnamed 20 dp button. */
class AccessibilityHarnessTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun theChecksCatchAnUnnamedSmallButton() {
        compose.enableAtfChecks()
        compose.setContent { Box(Modifier.size(20.dp).clickable {}) }
        val failed = runCatching { compose.onRoot().tryPerformAccessibilityChecks() }.isFailure
        assertTrue("ATF let an unnamed 20 dp button through", failed)
    }
}
