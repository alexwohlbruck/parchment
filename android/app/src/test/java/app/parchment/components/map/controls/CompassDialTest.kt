package app.parchment.components.map.controls

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w200dp-h200dp-xxxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompassDialTest {
    @get:Rule val compose = createComposeRule()

    private var bearing by mutableFloatStateOf(0f)
    private var pitch by mutableFloatStateOf(0f)
    private var dark by mutableStateOf(false)

    @Test fun thePointerTurnsAgainstTheMapAndTheCoinLeansBack() {
        compose.setContent {
            MaterialTheme(if (dark) darkColorScheme() else lightColorScheme()) {
                Box(Modifier.testTag("map").background(if (dark) Color(0xFF2B3550) else Color(0xFFC8E6A9)).padding(MARGIN.dp)) {
                    CompassDial({ bearing }, { pitch }, Modifier.size(DISC.dp))
                }
            }
        }
        val flat = draw("flat")
        val middle = flat.width / 2
        assertTrue("north is up", red(flat).let { (x, y) -> x in middle - 4..middle + 4 && y < flat.height / 3 })

        bearing = 90f
        val east = draw("east")
        assertTrue("facing east, north is left", red(east).let { (x, y) -> x < east.width / 3 && y in middle - 4..middle + 4 })

        bearing = 0f
        pitch = 60f
        val leaning = draw("leaning")
        val high = (red(flat).second - middle).toDouble() / (red(leaning).second - middle)
        assertEquals("half as tall at 60 degrees", 2.0, high, 0.15)
        pitch = 85f
        assertTrue("and no flatter beyond", draw("capped").sameAs(leaning))

        bearing = 30f
        pitch = 45f
        draw("turned")
        dark = true
        draw("turned-dark")
    }

    /** The middle of what is red. */
    private fun red(bitmap: Bitmap): Pair<Int, Int> {
        val hits = (0 until bitmap.height).flatMap { y -> (0 until bitmap.width).map { x -> x to y } }.filter { (x, y) ->
            bitmap.getPixel(x, y).let { android.graphics.Color.red(it) > 200 && android.graphics.Color.green(it) < 110 }
        }
        assertTrue("a red pointer", hits.size > 20)
        return hits.sumOf { it.first } / hits.size to hits.sumOf { it.second } / hits.size
    }

    /** Also kept in the build folder, to look at. */
    private fun draw(name: String): Bitmap {
        val bitmap = compose.onNodeWithTag("map").captureToImage().asAndroidBitmap()
        val folder = File("build/reports/compass").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private companion object {
        const val DISC = 40
        const val MARGIN = 10
    }
}
