package app.parchment.components.sheet

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.NavDisplay
import app.parchment.components.ui.reduceMotion

/** How far a shared-axis page travels as it fades. */
private val SHARED_AXIS_OFFSET = 30.dp

/**
 * M3's shared axis X for a sheet page, as `NavEntry` metadata: forward slides in from the end while fading, back and
 * predictive back reverse it, on the expressive scheme's springs. With animations off it's a plain fade.
 */
@Composable
fun sharedAxisXMetadata(): Map<String, Any> {
    val offset = with(LocalDensity.current) { SHARED_AXIS_OFFSET.roundToPx() }
    val motion = MaterialTheme.motionScheme
    val slide = motion.defaultSpatialSpec<IntOffset>()
    val fade = motion.defaultEffectsSpec<Float>()
    val still = reduceMotion()
    fun axis(direction: Int): ContentTransform =
        if (still) fadeIn(fade) togetherWith fadeOut(fade)
        else (slideInHorizontally(slide) { direction * offset } + fadeIn(fade)) togetherWith (slideOutHorizontally(slide) { -direction * offset } + fadeOut(fade))
    return NavDisplay.transitionSpec { axis(1) } + NavDisplay.popTransitionSpec { axis(-1) } + NavDisplay.predictivePopTransitionSpec { axis(-1) }
}
