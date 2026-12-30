package app.parchment.components.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import app.parchment.lib.car.CarArea
import app.parchment.lib.car.carHudArea
import app.parchment.lib.car.carSafeArea
import app.parchment.lib.guidance.SpeedDisplay
import app.parchment.lib.guidance.Speeding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarSpeedHudTest {
    private val full = CarArea(0, 0, 800, 400)
    private val controls = CarArea(312, 60, 720, 368)
    private val guided = CarSpeedReading(32, 35, false)

    @Test fun controlsHideAndReappearWithoutMovingTheCamera() {
        val noButtons = CarArea(312, 0, 800, 400)
        assertEquals(noButtons, carHudArea(800, 400, controls, noButtons))
        assertEquals(controls, carSafeArea(800, 400, controls, noButtons))
        assertEquals(controls, carHudArea(800, 400, controls, controls))
        assertEquals(draw(noButtons).getPixel(780, 365), draw(controls).getPixel(700, 333))
        assertEquals(255, Color.alpha(draw(noButtons).getPixel(780, 365)))
        assertEquals(0, Color.alpha(draw(controls).getPixel(780, 365)))
    }

    @Test fun unknownAndStaleHostBoundsFallBackToTheStableSurface() {
        assertEquals(controls, carHudArea(800, 400, controls, CarArea(0, 0, 0, 0)))
        assertEquals(controls, carHudArea(800, 400, controls, CarArea(820, 0, 960, 400)))
        assertEquals(full, carHudArea(800, 400, null, null))
        assertEquals(full, carHudArea(800, 400, null, CarArea(-10, -20, 900, 500)))
    }

    @Test fun noUnknownLimitOrMadeUpSpeedAndDisplayChoicesApply() {
        listOf(null, Double.NaN, Double.POSITIVE_INFINITY, -1.0, 0.0).forEach {
            assertNull(carSpeedReading(1.0, it, false, SpeedDisplay.Limit))
        }
        assertEquals(CarSpeedReading(2, null, false), carSpeedReading(0.9, null, false, SpeedDisplay.Both))
        assertEquals(CarSpeedReading(0, null, true), carSpeedReading(0.0, 70.0, true, SpeedDisplay.Speedometer))
        assertEquals(CarSpeedReading(null, 35, false), carSpeedReading(null, 56.0, false, SpeedDisplay.Both))
        assertNull(carSpeedReading(Double.NaN, null, true, SpeedDisplay.Both))
        assertNull(carSpeedReading(20.0, 50.0, true, SpeedDisplay.None))
        assertEquals(Speeding.Over, carSpeedReading(15.0, 50.0, true, SpeedDisplay.Both)?.warning)
        assertEquals(Speeding.FarOver, carSpeedReading(18.0, 50.0, true, SpeedDisplay.Both)?.warning)
    }

    @Test fun speedKeepsItsCornerWithOrWithoutSignAndNarrowDisplaysStack() {
        val noLimit = draw(full, CarSpeedReading(2, null, false))
        val both = draw(full)
        assertEquals(Color.TRANSPARENT, noLimit.getPixel(700, 365))
        assertEquals(255, Color.alpha(both.getPixel(700, 365)))
        assertEquals(noLimit.getPixel(780, 365), both.getPixel(780, 365))
        val narrow = CarArea(700, 75, 790, 375)
        val stacked = draw(narrow, CarSpeedReading(103, 110, true), dark = true)
        assertEquals(255, Color.alpha(stacked.getPixel(754, 283)))
        assertEquals(255, Color.alpha(stacked.getPixel(754, 341)))
        assertTrue((0 until 400).all { stacked.getPixel(699, it) == Color.TRANSPARENT })
        val cramped = draw(CarArea(700, 305, 790, 375))
        assertEquals(Color.TRANSPARENT, cramped.getPixel(754, 283))
        assertEquals(255, Color.alpha(cramped.getPixel(754, 341)))
    }

    private fun draw(area: CarArea, reading: CarSpeedReading = guided, dark: Boolean = false): Bitmap {
        val bitmap = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        CarSpeedHud().draw(canvas, area, 1f, reading, dark, if (reading.metric) "km/h" else "mph", "SPEED", "LIMIT")
        assertEquals(1, canvas.saveCount)
        return bitmap
    }
}
