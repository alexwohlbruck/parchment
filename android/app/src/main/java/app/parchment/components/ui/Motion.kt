package app.parchment.components.ui

import androidx.compose.ui.Alignment
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import android.content.ContentResolver
import android.provider.Settings
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.parchment.lib.power.PowerSaver

/**
 * M3's shared axis X (00c): a 30 dp slide with a fade, on the theme's expressive springs. With Reduce Motion ([reduced])
 * it's the fade alone.
 */
class SharedAxisX(
    private val slidePx: Int,
    private val spatial: FiniteAnimationSpec<IntOffset>,
    private val effects: FiniteAnimationSpec<Float>,
    private val reduced: Boolean = false,
) {
    fun forward(): ContentTransform = transform(slidePx)

    fun backward(): ContentTransform = transform(-slidePx)

    /** [forward] when [ahead] moves to a later neighbour, else [backward]: for tabs and steps. */
    fun between(ahead: Boolean): ContentTransform = if (ahead) forward() else backward()

    private fun transform(offset: Int): ContentTransform {
        if (reduced) return fadeIn(effects) togetherWith fadeOut(effects)
        val enter: EnterTransition = slideInHorizontally(spatial) { offset } + fadeIn(effects)
        val exit: ExitTransition = slideOutHorizontally(spatial) { -offset } + fadeOut(effects)
        return enter togetherWith exit
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberSharedAxisX(): SharedAxisX {
    val slide = with(LocalDensity.current) { 30.dp.roundToPx() }
    val scheme = MaterialTheme.motionScheme
    val reduced = rememberReduceMotion()
    return SharedAxisX(slide, scheme.defaultSpatialSpec(), scheme.defaultEffectsSpec(), reduced)
}

/** Reduce Motion on Android: animations turned off in the developer or accessibility settings, or by extreme battery saver. */
@Composable
fun rememberReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val saver = LocalPowerSaver.current
    val systemOff = remember(resolver) { animationsOff(resolver) }
    return systemOff || saver == PowerSaver.Extreme
}

/** [rememberReduceMotion] outside composition. */
fun reduceMotion(resolver: ContentResolver, saver: PowerSaver) = animationsOff(resolver) || saver == PowerSaver.Extreme

private fun animationsOff(resolver: ContentResolver) = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** The battery saver level in effect, provided beside the app container. */
val LocalPowerSaver = compositionLocalOf { PowerSaver.Off }

/** The layout shared elements move within; null where there's none, such as a dialog. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** The page transition of the stack this content sits in; null outside one. */
val LocalPageTransitionScope = compositionLocalOf<AnimatedContentScope?> { null }

/** A container transform between pages: this bounds grows into the matching [key]'s on the page pushed or popped. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedPageContainer(key: Any): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val page = LocalPageTransitionScope.current ?: return this
    if (rememberReduceMotion()) return this
    return with(shared) {
        this@sharedPageContainer.sharedBounds(rememberSharedContentState(key), page, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds)
    }
}

/** One element, such as a title or an icon, that moves between pages to the matching [key]. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedPageElement(key: Any): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val page = LocalPageTransitionScope.current ?: return this
    if (rememberReduceMotion()) return this
    return with(shared) { this@sharedPageElement.sharedElement(rememberSharedContentState(key), page) }
}

/**
 * Shared axis X for tab content that lives in a lazy list, where `AnimatedContent` can't wrap it: the new tab's items
 * slide in from the side of the tab they come from as they fade up. Nothing moves with Reduce Motion.
 */
@Stable
class TabShift internal constructor(internal val offset: Animatable<Float, AnimationVector1D>, internal val slidePx: Float)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberTabShift(index: Int): TabShift? {
    if (rememberReduceMotion()) return null
    val slide = with(LocalDensity.current) { 30.dp.toPx() }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val shift = remember { TabShift(Animatable(0f), slide) }
    var shown by remember { mutableIntStateOf(index) }
    LaunchedEffect(index) {
        if (index == shown) return@LaunchedEffect
        shift.offset.snapTo(if (index > shown) slide else -slide)
        shown = index
        shift.offset.animateTo(0f, spec)
    }
    return shift
}

val LocalTabShift = compositionLocalOf<TabShift?> { null }

/** Moves with the surrounding [LocalTabShift]. */
@Composable
fun Modifier.tabShift(): Modifier {
    val shift = LocalTabShift.current ?: return this
    return graphicsLayer {
        translationX = shift.offset.value
        alpha = 1f - abs(shift.offset.value) / shift.slidePx
    }
}

/**
 * Rows a disclosure reveals: they grow down from under the row that opened them, clipped to their own bounds so nothing
 * draws over the content above, and fade in on the expressive scheme. Reduce Motion fades only.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DisclosureContent(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.motionScheme
    val reduced = rememberReduceMotion()
    val effects = scheme.defaultEffectsSpec<Float>()
    val enter = if (reduced) fadeIn(effects) else expandVertically(scheme.defaultSpatialSpec(), expandFrom = Alignment.Top, clip = true) + fadeIn(effects)
    val exit = if (reduced) fadeOut(effects) else shrinkVertically(scheme.defaultSpatialSpec(), shrinkTowards = Alignment.Top, clip = true) + fadeOut(effects)
    AnimatedVisibility(visible, modifier, enter = enter, exit = exit) { content() }
}

/** A disclosure chevron's turn, on the expressive scheme's spatial spring. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberChevronRotation(expanded: Boolean, degrees: Float = 180f): Float {
    val rotation by animateFloatAsState(if (expanded) degrees else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "chevron")
    return rotation
}
