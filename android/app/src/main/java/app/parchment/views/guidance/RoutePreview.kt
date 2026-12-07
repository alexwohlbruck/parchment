package app.parchment.views.guidance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.directions.ManeuverIcon
import app.parchment.components.directions.longDuration
import app.parchment.components.map.GuidanceDrawing
import app.parchment.lib.guidance.PREVIEW_FLY_MS
import app.parchment.lib.guidance.legDestination
import app.parchment.lib.guidance.previewFocus
import app.parchment.lib.guidance.previewOverview
import app.parchment.lib.guidance.stepText
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.units.formatDistance
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.stores.guidance.RoutePreviewState

private const val OVERVIEW_MAX_ZOOM = 18.0
private val CARD_MARGIN = 8.dp

/** The web's `RoutePreview.vue` on a phone: the leg's guidance line on the map and a card stepping through its turns. */
@Composable
fun RoutePreview(@Suppress("UNUSED_PARAMETER") route: Route) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val store = container.routePreviewStore
    val state by store.state.collectAsStateWithLifecycle()
    val guidance by container.guidanceStore.state.collectAsStateWithLifecycle()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = unitSystem == UnitSystem.Metric

    LaunchedEffect(Unit) {
        if (!store.state.value.isOpen) {
            if (navigator.backStack.size > 1) navigator.back() else navigator.replace(Route.Directions())
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            store.close()
            if (!container.guidanceStore.state.value.isActive) canvas.guidance = null
        }
    }

    val navRoute = state.route
    LaunchedEffect(navRoute, state.stepIndex, guidance.isActive) {
        if (navRoute == null || guidance.isActive) return@LaunchedEffect
        val previous = state.stepIndex?.let { state.steps.getOrNull(it - 1)?.startDistance } ?: 0.0
        canvas.guidance = GuidanceDrawing(navRoute, previous)
    }

    // The map's padding keeps the route above the card; the map screen sets it only when its sheets move.
    var cardHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(cardHeight) {
        if (cardHeight == 0) return@LaunchedEffect
        snapshotFlow { canvas.bottomPadding }.collect { if (it != cardHeight) canvas.bottomPadding = cardHeight }
    }
    DisposableEffect(Unit) { onDispose { canvas.bottomPadding = 0 } }

    LaunchedEffect(navRoute, state.stepIndex, cardHeight > 0) {
        if (navRoute == null || cardHeight == 0) return@LaunchedEffect
        val step = state.step
        if (step == null) {
            previewOverview(navRoute)?.let { canvas.fitVisible(it, OVERVIEW_MAX_ZOOM, PREVIEW_FLY_MS.toInt(), flat = true) }
        } else {
            val target = previewFocus(navRoute, step)
            canvas.flyGuidanceCamera(target.center, target.zoom, target.pitch, target.bearing, PREVIEW_FLY_MS.toInt())
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (state.isOpen) PreviewCard(
            state = state,
            metric = metric,
            onOverview = store::overview,
            onPrevious = store::previous,
            onNext = store::next,
            onClose = navigator::back,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(CARD_MARGIN)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .onSizeChanged { cardHeight = it.height },
        )
    }
}

/** `PreviewStepCard`: the overview or one step, then Overview, Previous, the step count and Next. */
@Composable
private fun PreviewCard(
    state: RoutePreviewState,
    metric: Boolean,
    onOverview: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val step = state.step
    val route = state.route ?: return
    Surface(modifier, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp, shadowElevation = 3.dp) {
        Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
            Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
                if (step != null) {
                    ManeuverIcon(step.kind, Modifier.padding(top = 12.dp, end = 16.dp).size(36.dp), exit = step.instruction.exitNumber)
                }
                Column(Modifier.weight(1f).padding(top = 12.dp)) {
                    val title = if (step != null) stepText(step.instruction, t) else legDestination(state.segments) ?: t("guidance.preview.title")
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    val detail = if (step != null) {
                        val length = (state.steps.getOrNull(step.index + 1)?.startDistance ?: route.length) - step.startDistance
                        if (length > 0) t("guidance.preview.for", mapOf("distance" to formatDistance(length, metric))) else null
                    } else {
                        "${longDuration(state.segments.sumOf { it.duration })} · ${formatDistance(route.length, metric)}"
                    }
                    detail?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), color = muted, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = t("guidance.preview.close"))
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOverview, enabled = step != null) {
                    Icon(painterResource(R.drawable.ic_map), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(t("guidance.preview.overview"))
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onPrevious, enabled = state.hasPrevious) {
                        Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = t("guidance.preview.previous"))
                    }
                    Text(
                        if (step != null) t("guidance.preview.stepOf", mapOf("n" to "${step.index + 1}", "total" to "${state.steps.size}"))
                        else t("guidance.preview.steps", mapOf("n" to "${state.steps.size}")),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = muted,
                        modifier = Modifier.widthIn(min = 64.dp),
                        textAlign = TextAlign.Center,
                    )
                    FilledTonalIconButton(onClick = onNext, enabled = state.hasNext) {
                        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = t("guidance.preview.next"))
                    }
                }
            }
        }
    }
}
