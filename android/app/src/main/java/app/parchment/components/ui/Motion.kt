package app.parchment.components.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/** M3's shared axis X (00c): a 30 dp slide with a fade, on the theme's expressive springs. */
class SharedAxisX(private val slidePx: Int, private val spatial: FiniteAnimationSpec<IntOffset>, private val effects: FiniteAnimationSpec<Float>) {
    fun forward(): ContentTransform =
        (slideInHorizontally(spatial) { slidePx } + fadeIn(effects)) togetherWith (slideOutHorizontally(spatial) { -slidePx } + fadeOut(effects))

    fun backward(): ContentTransform =
        (slideInHorizontally(spatial) { -slidePx } + fadeIn(effects)) togetherWith (slideOutHorizontally(spatial) { slidePx } + fadeOut(effects))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberSharedAxisX(): SharedAxisX {
    val slide = with(LocalDensity.current) { 30.dp.roundToPx() }
    val scheme = MaterialTheme.motionScheme
    return SharedAxisX(slide, scheme.defaultSpatialSpec(), scheme.defaultEffectsSpec())
}
