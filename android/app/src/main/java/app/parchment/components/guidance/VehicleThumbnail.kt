package app.parchment.components.guidance

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import app.parchment.components.directions.cssColor
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.guidance.VehicleIndicator
import app.parchment.lib.guidance.inkOn

private class Car(val body: Path, val glass: Path, val wheels: List<Float>)

private fun path(d: String) = PathParser().parsePathString(d).toPath()

/** The cars' side views, in the web's 56 × 36 box (`VehicleThumbnail.vue`). */
private val CARS by lazy {
    mapOf(
        VehicleIndicator.Hatchback to Car(
            path("M8 28.5V24c0-1.6 1-2.6 2.6-3l7.4-1.7 6.2-5.2c.8-.6 1.7-1 2.7-1h13.6c1.4 0 2.6.9 3 2.2l2.6 6.4c.5 1.2.9 2.4.9 3.7v3.1z"),
            path("M20.5 19.4l5-4.3c.4-.3.9-.5 1.4-.5H32v4.8zM34 14.6h5.7c.6 0 1.1.4 1.3.9l1.6 3.9H34z"),
            listOf(16.5f, 39.5f),
        ),
        VehicleIndicator.Suv to Car(
            path("M6 29v-5.5c0-1.5 1-2.6 2.4-2.9l7.6-1.7 4.7-6.3c.7-.9 1.7-1.4 2.8-1.4h20.1c1.4 0 2.6 1 2.9 2.4l1.3 6.2c.2.8.2 1.6.2 2.4V29z"),
            path("M18.8 19.1l4-5.3c.3-.4.8-.6 1.3-.6H31v5.9zM33 13.2h9.5c.6 0 1.1.4 1.2 1l.9 4.7H33z"),
            listOf(15f, 41f),
        ),
        VehicleIndicator.Pickup to Car(
            path("M4 29v-5.6c0-1.4.9-2.5 2.3-2.8l6.9-1.6 4.6-5.8c.6-.8 1.6-1.2 2.6-1.2H30c1.1 0 2 .9 2 2V21h18.2c1 0 1.8.8 1.8 1.8V29z"),
            path("M15.9 19.2l3.8-4.8c.3-.4.7-.6 1.2-.6H29.5v5.4z"),
            listOf(13f, 43f),
        ),
    )
}

private val ARROW by lazy { path("M28 9.5l6 14.5-6-3.3-6 3.3z") }
private val FRAME by lazy { path("M16 25l7-10h11l-7 10zM34 15l6 10M23 15l-1.5-3M35 12.5l-1 2.5") }
private val BARS by lazy { path("M22 11.5l10-6.5M32 5l3.5 7") }

/** Car glass, tyres and hubs: the web's fixed vehicle colours, part of the drawing rather than the theme. */
private val GLASS = Color(0xD91E2A36)
private val TYRE = Color(0xFF1B1C1E)
private val HUB = Color(0xFF8A8F96)

/** The guidance vehicle in miniature (`VehicleThumbnail.vue`): the arrow disc, a car side-on, or a bike, in its colour. */
@Composable
fun VehicleThumbnail(choice: VehicleChoice, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val color = remember(choice.color) { cssColor(choice.color) }
    val arrowInk = remember(choice.color) { cssColor(inkOn(choice.color)) }
    Canvas(modifier.aspectRatio(56f / 36f)) {
        scale(size.width / 56f, size.height / 36f, pivot = Offset.Zero) {
            when (choice.indicator) {
                VehicleIndicator.Arrow -> {
                    drawCircle(Color.Black.copy(alpha = 0.15f), 14.5f, Offset(28f, 18.6f))
                    drawCircle(Color.White, 14f, Offset(28f, 18f))
                    drawCircle(color, 11.5f, Offset(28f, 18f))
                    drawPath(ARROW, arrowInk)
                }
                VehicleIndicator.Bike -> bike(color, ink)
                else -> CARS[choice.indicator]?.let { car(it, color, ink) }
            }
        }
    }
}

private fun DrawScope.car(car: Car, color: Color, ink: Color) {
    drawOval(ink.copy(alpha = 0.12f), Offset(4f, 29f), Size(48f, 4f))
    drawPath(car.body, color)
    drawPath(car.body, Color.Black.copy(alpha = 0.25f), style = Stroke(0.6f))
    drawPath(car.glass, GLASS)
    car.wheels.forEach { x ->
        drawCircle(TYRE, 4.6f, Offset(x, 28.5f))
        drawCircle(HUB, 2f, Offset(x, 28.5f))
    }
}

private fun DrawScope.bike(color: Color, ink: Color) {
    withTransform({ scale(-1f, 1f, pivot = Offset(28f, 18f)) }) {
        drawOval(ink.copy(alpha = 0.12f), Offset(8f, 30.4f), Size(40f, 3.2f))
        listOf(16f, 40f).forEach { drawCircle(ink, 6.5f, Offset(it, 25f), style = Stroke(2f)) }
        drawPath(FRAME, color, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(BARS, color, style = Stroke(3.6f, cap = StrokeCap.Round))
        drawCircle(ink, 2.4f, Offset(34f, 3.6f))
    }
}
