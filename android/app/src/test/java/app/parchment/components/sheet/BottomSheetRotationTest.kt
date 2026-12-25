package app.parchment.components.sheet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp")
class BottomSheetRotationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a half-open sheet stays half open when the window gets shorter`() {
        val state = BottomSheetState(SheetDetent.Half)
        var height by mutableStateOf(880.dp)
        compose.setContent {
            Box(Modifier.fillMaxWidth().height(height)) {
                BottomSheet(state, peekHeight = 80.dp, hideable = true, floating = false) { Text("Library") }
            }
        }
        compose.waitForIdle()
        height = 380.dp
        compose.waitForIdle()
        assertEquals(SheetDetent.Half, state.detent)
        assertEquals(state.offsets.half, state.top, 0.5f)
    }
}
