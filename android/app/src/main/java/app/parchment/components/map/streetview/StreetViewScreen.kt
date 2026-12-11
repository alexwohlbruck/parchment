package app.parchment.components.map.streetview

import androidx.compose.runtime.derivedStateOf
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.Activity
import app.parchment.styles.LocalDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.parchment.R
import app.parchment.components.map.streetview.panorama.PanoramaView
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.openInAppBrowser
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.streetview.headingWord
import app.parchment.lib.streetview.moveSectors
import app.parchment.lib.streetview.tapTarget
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// `StreetView.vue` and `StreetViewPip.vue`, presented as Google Maps' Street View: the imagery large with the map
// in an inset, a floating toolbar to step along the sequence, and the credit Mapillary's licence asks for.

private const val ENTRY_SCALE = 0.92f
private const val BACK_SCALE = 0.1f
private val INSET_SHAPE = RoundedCornerShape(16.dp)
/** The peek card's medium shape, which the imagery's corners start from as it grows. */
private val PEEK_CORNER = 12.dp
private const val THUMB_FADE_MS = 250
private const val TURN_DEGREES = 45.0
/** A proper noun the licence names, never translated. */
private const val MAPILLARY_NAME = "Mapillary"

/** The imagery, behind the map's inset or in its own inset once swapped. Lives beside the map, under the app's views. */
@Composable
fun StreetViewImagery(state: StreetViewState) {
    if (state.imageId == null && state.enter.value == 0f) return
    val t = rememberTranslate()
    val swap = state.swapProgress.value
    val inset = swap > 0.5f
    val origin = state.origin
    val growing by remember(state) { derivedStateOf { state.growing() } }
    val thumbAlpha by animateFloatAsState(if (state.texture == null) 1f else 0f, tween(THUMB_FADE_MS), label = "thumb")
    Box(
        Modifier
            .zIndex(if (inset) 0f else if (growing) 1f else -1f)
            .growFrom({ state.origin?.bounds }, { state.enter.value })
            .streetFrame { state.imageryToInset() }
            .graphicsLayer {
                val back = 1 - BACK_SCALE * state.back
                if (origin != null) {
                    scaleX = back
                    scaleY = back
                    if (state.enter.value < 1f) {
                        shape = RoundedCornerShape(PEEK_CORNER * (1 - state.enter.value))
                        clip = true
                    }
                } else {
                    val entry = ENTRY_SCALE + (1 - ENTRY_SCALE) * state.enter.value
                    scaleX = entry * back
                    scaleY = entry * back
                    alpha = state.enter.value
                }
                if (swap > 0f) {
                    shape = INSET_SHAPE
                    clip = true
                    shadowElevation = 3.dp.toPx() * swap
                }
            }
            .background(Color.Black),
    ) {
        PanoramaView(
            state,
            onTap = { heading, pitch ->
                val image = state.current ?: return@PanoramaView
                tapTarget(image.position, heading, pitch, state.neighbours, image.image.id)?.let { state.moveTo?.invoke(it.id) }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (origin != null && thumbAlpha > 0f) {
            AsyncImage(
                model = origin.thumbUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = thumbAlpha },
            )
        }
        Box(Modifier.fillMaxSize().panoramaSemantics(state, t))
        AnimatedVisibility(state.loading, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(if (state.current == null) Color.Black.copy(alpha = 0.3f) else Color.Transparent), contentAlignment = Alignment.Center) {
                LoadingIndicatorWhite()
            }
        }
        state.failure?.let { failure ->
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                if (failure == StreetFailure.Offline) {
                    EmptyState(t("offline.emptyState.title"), t("offline.emptyState.description"), action = t("offline.retry") to { state.failure = null; state.attempt++ }) {
                        Icon(painterResource(R.drawable.ic_wifi_off), null, Modifier.size(48.dp))
                    }
                } else {
                    EmptyState(t("streetView.unavailable.title"), t("streetView.unavailable.description")) {
                        Icon(painterResource(R.drawable.ic_streetview), null, Modifier.size(48.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingIndicatorWhite() = LoadingIndicator(color = Color.White)

/** TalkBack: where the view faces, turning 45° either way, and a move per direction with somewhere to go. */
private fun Modifier.panoramaSemantics(state: StreetViewState, t: Translate) = semantics {
    val heading = t("guidance.voice.headings.${headingWord(state.view.heading)}")
    contentDescription = t("streetView.facing", mapOf("heading" to heading))
    stateDescription = heading
    val turn = { by: Double -> state.view = state.clamp(state.view.copy(heading = state.view.heading + by)); true }
    val image = state.current
    val moves = image?.let { moveSectors(it.position, state.neighbours, it.image.id) }.orEmpty().map { (sector, neighbour) ->
        CustomAccessibilityAction(t("streetView.move", mapOf("heading" to t("guidance.voice.headings.${headingWord(sector)}")))) {
            state.moveTo?.invoke(neighbour.id)
            true
        }
    }
    customActions = listOf(
        CustomAccessibilityAction(t("guidance.voice.headings.${headingWord(state.view.heading - TURN_DEGREES)}")) { turn(-TURN_DEGREES) },
        CustomAccessibilityAction(t("guidance.voice.headings.${headingWord(state.view.heading + TURN_DEGREES)}")) { turn(TURN_DEGREES) },
    ) + moves
}

/**
 * The controls over street view: Close and Swap at the inset's corners, the step toolbar and the credit along the
 * bottom of the imagery, and Back (with its predictive preview) leaving it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StreetViewChrome(state: StreetViewState, navigator: AppNavigator) {
    if (navigator.current !is Route.Street) return
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val reduced = rememberReduceMotion()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val close: () -> Unit = {
        scope.launch {
            leaveStreetView(state, reduced)
            if (navigator.backStack.size > 1) navigator.back() else navigator.home()
        }
    }
    LaunchedEffect(state.swapped) { state.swapProgress.animateTo(if (state.swapped) 1f else 0f, spatial) }
    LightSystemBars(enabled = !state.swapped && state.failure == null)
    PredictiveBackHandler { progress ->
        try {
            progress.collect { state.back = it.progress }
            state.back = 0f
            close()
        } catch (e: CancellationException) {
            state.back = 0f
            throw e
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = state.mapEnter.value }) {
        val density = LocalDensity.current
        val statusTop = WindowInsets.statusBars.getTop(density)
        val inset = with(density) { streetInset(constraints.maxWidth, statusTop, density) }
        val buttonInset = 8.dp
        val colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        val swapLabel = t("map.controls.swapViews")
        FilledTonalIconButton(
            onClick = { state.swapped = !state.swapped },
            colors = colors,
            modifier = Modifier.offset { IntOffset(inset.left + buttonInset.roundToPx(), inset.top + buttonInset.roundToPx()) },
        ) {
            Icon(painterResource(if (state.swapped) R.drawable.ic_open_in_full else R.drawable.ic_close_fullscreen), swapLabel)
        }
        FilledTonalIconButton(
            onClick = close,
            colors = colors,
            modifier = Modifier.offset { IntOffset(inset.right - buttonInset.roundToPx() - 48.dp.roundToPx(), inset.top + buttonInset.roundToPx()) },
        ) {
            Icon(painterResource(R.drawable.ic_close), t("general.close"))
        }

        if (!state.swapped && state.failure == null) Column(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Attribution(state, t, Modifier.padding(start = 12.dp))
            StepToolbar(state, t, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StepToolbar(state: StreetViewState, t: Translate, modifier: Modifier = Modifier) {
    val id = state.current?.image?.id
    val sequence = state.sequence
    val index = id?.let { sequence?.indexOf(it) } ?: -1
    val previous = sequence?.getOrNull(index - 1)?.takeIf { index > 0 }
    val next = sequence?.getOrNull(index + 1)?.takeIf { index >= 0 }
    HorizontalFloatingToolbar(expanded = true, modifier = modifier) {
        IconButton(onClick = { previous?.let { state.moveTo?.invoke(it) } }, enabled = previous != null) {
            Icon(painterResource(R.drawable.ic_chevron_left), t("streetView.stepBack"))
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_navigation), null, Modifier.rotate(state.view.heading.toFloat()), tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = { next?.let { state.moveTo?.invoke(it) } }, enabled = next != null) {
            Icon(painterResource(R.drawable.ic_chevron_right), t("streetView.stepForward"))
        }
    }
}

/** "Mapillary · creator · date", the credit CC BY-SA asks for; tapping it offers the image on Mapillary. */
@Composable
private fun Attribution(state: StreetViewState, t: Translate, modifier: Modifier = Modifier) {
    val image = state.current?.image ?: return
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val date = image.capturedAt?.let {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
    }
    val credit = t("streetView.capturedBy", mapOf("creator" to (image.creator?.username ?: ""), "date" to (date ?: "")))
    Box(modifier) {
        Text(
            listOf(MAPILLARY_NAME, credit).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 4f)),
            color = Color.White,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { menu = true }.padding(4.dp),
        )
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(t("streetView.openInMapillary")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_open_in_new), null) },
                onClick = {
                    menu = false
                    openInAppBrowser(context, "https://www.mapillary.com/app/?pKey=${image.id}&focus=photo")
                },
            )
        }
    }
}

/** Light status and navigation icons while the imagery fills the screen, as over any photo; the theme's otherwise. */
@Composable
private fun LightSystemBars(enabled: Boolean) {
    val view = LocalView.current
    val dark = LocalDarkTheme.current
    DisposableEffect(view, enabled, dark) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !enabled && !dark
        controller?.isAppearanceLightNavigationBars = !enabled && !dark
        onDispose {
            controller?.isAppearanceLightStatusBars = !dark
            controller?.isAppearanceLightNavigationBars = !dark
        }
    }
}
