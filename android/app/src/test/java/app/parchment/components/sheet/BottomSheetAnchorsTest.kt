package app.parchment.components.sheet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp")
class BottomSheetAnchorsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a button in the sheet still takes taps after its anchors move during a drag`() {
        val state = BottomSheetState(SheetDetent.Peek)
        var topBar by mutableStateOf(0.dp)
        var taps by mutableIntStateOf(0)
        compose.setContent {
            Box(Modifier.fillMaxWidth().height(880.dp)) {
                CompositionLocalProvider(LocalTopBarInset provides topBar) {
                    BottomSheet(state, peekHeight = 120.dp, halfRatio = null, floating = false) {
                        Button(onClick = { taps++ }, modifier = Modifier.testTag("end")) { Text("End") }
                    }
                }
            }
        }
        compose.waitForIdle()

        val sheet = compose.onNodeWithTag("end")
        sheet.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -40f)) }
        }
        topBar = 160.dp
        compose.waitForIdle()
        sheet.performTouchInput {
            repeat(10) { moveBy(Offset(0f, -40f)) }
            up()
        }
        compose.waitForIdle()

        sheet.performClick()
        assertEquals(1, taps)
        assertFalse(state.draggable.isAnimationRunning)
        assertEquals(state.offsets.of(state.detent), state.top, 0.5f)
    }
}
