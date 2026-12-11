package app.parchment.components.library.routes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.directions.cssColor
import app.parchment.components.ui.LucideIcon
import app.parchment.components.directions.ManeuverIcon
import app.parchment.lib.directions.Climb
import app.parchment.lib.directions.ClimbCategory
import app.parchment.lib.directions.PROFILE_TABS
import app.parchment.lib.directions.RouteCue
import app.parchment.lib.directions.detectClimbs
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.directions.routeCues
import app.parchment.lib.directions.sliceAlong
import app.parchment.router.LocalMapCanvasState
import app.parchment.types.GeometryBounds
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import app.parchment.lib.directions.ProfilePoint
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteProfileType
import app.parchment.lib.directions.SurfaceKind
import app.parchment.lib.directions.SurfaceShare
import app.parchment.lib.directions.cumulativeDistances
import app.parchment.lib.directions.edgesForProfile
import app.parchment.lib.directions.elevationDomain
import app.parchment.lib.directions.elevationProfile
import app.parchment.lib.directions.elevationRange
import app.parchment.lib.directions.findEdgeIndex
import app.parchment.lib.directions.getEdgeCategory
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.directions.maxGrade
import app.parchment.lib.directions.nearestPoint
import app.parchment.lib.directions.pointAlong
import app.parchment.lib.directions.profileRuns
import app.parchment.lib.directions.profileStats
import app.parchment.lib.directions.profileSummary
import app.parchment.lib.directions.routeEdges
import app.parchment.lib.directions.routeGradientStops
import app.parchment.lib.directions.surfaceBreakdown
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.units.formatDistance
import app.parchment.lib.units.formatElevation
import app.parchment.stores.library.RouteInsightsProfile
import app.parchment.stores.UnitSystem
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt

private val CHART_HEIGHT = 120.dp

/**
 * `RouteInsights.vue` with `ElevationChart.vue`, `RouteProfileStats.vue`, `RouteClimbList.vue` and `RouteCueSheet.vue`:
 * the elevation chart coloured by a profile, scrubbed to a point on the map, the highest, lowest and steepest figures and
 * the surface bar, then the climbs and the turns.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteInsights(geometry: List<List<Double>>, elevation: List<Double>?, segments: List<JsonObject>, mode: String, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val store = container.routeInsightsStore
    val t = rememberTranslate()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = unitSystem == UnitSystem.Metric
    val owner = remember { Any() }

    val distances = remember(geometry) { cumulativeDistances(geometry) }
    val total = distances.lastOrNull() ?: 0.0
    val data = remember(geometry, elevation) { elevationProfile(geometry, elevation) }
    val edges = remember(segments, distances) { routeEdges(segments, distances) }
    // `visibleTabs`: the mode's profiles; without edges only incline, which reads the elevation.
    val profiles = PROFILE_TABS.filter { mode in it.modes }.map { it.id }.let { tabs -> if (edges.isEmpty()) tabs.filter { it == RouteProfileType.Incline } else tabs }
    var chosen by remember { mutableStateOf(RouteProfileType.Incline) }
    val profile = if (chosen in profiles) chosen else profiles.firstOrNull() ?: RouteProfileType.Incline
    val profileEdges = remember(profile, edges, data) { edgesForProfile(profile, edges, data) }
    var scrub by remember { mutableStateOf<Double?>(null) }
    val color = getTravelModeColor(mode)
    val climbs = remember(data) { detectClimbs(data) }
    val cues = remember(segments, distances) { routeCues(segments, distances) }
    var selectedClimb by remember(geometry) { mutableStateOf<Int?>(null) }
    var pinned by remember(geometry) { mutableStateOf<List<Double>?>(null) }
    val map = LocalMapCanvasState.current

    LaunchedEffect(geometry, profileEdges, profile, color) {
        store.show(owner, if (profile in profiles && profileEdges.isNotEmpty() && total > 0 && geometry.size > 1) {
            RouteInsightsProfile(geometry, routeGradientStops(profileEdges, total, profile, color, false), color)
        } else null)
    }
    LaunchedEffect(scrub, pinned) { store.hover.value = scrub?.let { pointAlong(geometry, distances, it) } ?: pinned }
    LaunchedEffect(selectedClimb, climbs) {
        val climb = selectedClimb?.let(climbs::getOrNull)
        store.highlight.value = climb?.let { sliceAlong(geometry, distances, it.startDistance, it.endDistance) }
    }
    DisposableEffect(Unit) { onDispose { store.clear(owner) } }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (profileEdges.isNotEmpty()) {
            val stats = remember(profileEdges, profile) { profileStats(profileEdges, profile) }
            Row(Modifier.alpha(if (scrub == null) 1f else 0f), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(profileSummary(stats, profile, t), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        stats.take(4).forEach { stat -> Dot(cssColor(stat.color), "${stat.percentage}% ${t(stat.labelKey).lowercase()}") }
                    }
                }
                if (profiles.size > 1) ProfileMenu(profile, profiles, t) { chosen = it }
            }
        }
        if (data.size > 1) ElevationChart(data, mode, profile, profileEdges, edges, profiles, metric, scrub, { scrub = it }, t, climbs, selectedClimb)
        Figures(data, surfaceBreakdown(edges, total), metric, t)
        if (climbs.isNotEmpty()) ClimbList(climbs, selectedClimb, metric, t) { index ->
            selectedClimb = index.takeIf { it != selectedClimb }
            val climb = selectedClimb?.let(climbs::getOrNull) ?: return@ClimbList
            val stretch = sliceAlong(geometry, distances, climb.startDistance, climb.endDistance)
            map.fitBounds(GeometryBounds(stretch.minOf { it[1] }, stretch.minOf { it[0] }, stretch.maxOf { it[1] }, stretch.maxOf { it[0] }), 22.0)
        }
        if (cues.isNotEmpty()) TurnList(cues, metric, t) { cue ->
            pinned = cue.coordinate
            val (lng, lat) = cue.coordinate
            map.fitBounds(GeometryBounds(lat, lng, lat, lng), 17.0)
        }
    }
}

/** A climb's category as the chart and the list label it. */
private fun categoryLabel(climb: Climb, t: app.parchment.lib.i18n.Translate) = when (val category = climb.category) {
    null -> null
    ClimbCategory.HC -> t("library.routeInsights.categoryHC")
    else -> t("library.routeInsights.category", mapOf("category" to category.id))
}

@Composable
private fun SectionTitle(title: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text("$count", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ClimbList(climbs: List<Climb>, selected: Int?, metric: Boolean, t: app.parchment.lib.i18n.Translate, onPick: (Int) -> Unit) {
    Column(Modifier.padding(top = 4.dp)) {
        SectionTitle(t("library.routeInsights.climbs"), climbs.size, Modifier.padding(bottom = 2.dp))
        climbs.forEachIndexed { index, climb ->
            val picked = index == selected
            val tnum = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(picked, role = Role.Button) { onPick(index) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        t("library.routeInsights.climb", mapOf("distance" to formatDistance(climb.length, metric), "grade" to "%.1f%%".format(climb.averageGrade))),
                        style = tnum, fontWeight = FontWeight.Medium, maxLines = 1,
                    )
                    Text(
                        t("library.routeInsights.climbDetail", mapOf(
                            "gain" to formatElevation(climb.gain, metric),
                            "grade" to "${climb.maxGrade.roundToInt()}%",
                            "distance" to formatDistance(climb.startDistance, metric),
                        )),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                categoryLabel(climb, t)?.let { label ->
                    Surface(shape = CircleShape, color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (picked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) {
                        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnList(cues: List<RouteCue>, metric: Boolean, t: app.parchment.lib.i18n.Translate, onPick: (RouteCue) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "turns-chevron")
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = t(if (open) "general.collapse" else "general.expand"), role = Role.Button) { open = !open }
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(t("library.routeInsights.turns"), cues.size, Modifier.weight(1f).semantics { heading() })
            LucideIcon("ChevronDown", 18.dp, Modifier.rotate(turn), tint = muted)
        }
        AnimatedVisibility(open) {
            Column {
                cues.forEachIndexed { index, cue ->
                    val since = if (index > 0) cue.startDistance - cues[index - 1].startDistance else null
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(cue) }
                            .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ManeuverIcon(maneuverKind(cue.type, cue.modifier), Modifier.size(20.dp), cue.exitNumber, tint = muted)
                        Text(cue.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            since?.let { Text(formatDistance(it, metric), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")) }
                            Text(formatDistance(cue.startDistance, metric), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileMenu(profile: RouteProfileType, profiles: List<RouteProfileType>, t: app.parchment.lib.i18n.Translate, choose: (RouteProfileType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = t("directions.colorBy.label")
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = label }) {
            Text(t(PROFILE_TABS.first { it.id == profile }.labelKey))
            LucideIcon("ChevronsUpDown", 16.dp, Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            profiles.forEach { id ->
                DropdownMenuItem(text = { Text(t(PROFILE_TABS.first { it.id == id }.labelKey)) }, onClick = { open = false; choose(id) },
                    trailingIcon = { if (id == profile) LucideIcon("Check", 18.dp) })
            }
        }
    }
}

@Composable
private fun ElevationChart(
    data: List<ProfilePoint>,
    mode: String,
    profile: RouteProfileType,
    profileEdges: List<RouteEdgeSegment>,
    edges: List<RouteEdgeSegment>,
    profiles: List<RouteProfileType>,
    metric: Boolean,
    scrub: Double?,
    onScrub: (Double?) -> Unit,
    t: app.parchment.lib.i18n.Translate,
    climbs: List<Climb>,
    selectedClimb: Int?,
) {
    val accent = MaterialTheme.colorScheme.primary
    val bandColor = MaterialTheme.colorScheme.onSurface
    val bandLabelStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium)
    val rule = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    val length = data.last().distance
    val (low, high) = remember(data) { elevationDomain(data) }
    val range = remember(data) { elevationRange(data) }
    // Unknown categories take the accent, as the web's `hsl(var(--primary))`; neighbouring runs of one colour draw as one.
    val runs = remember(data, profileEdges, profile, accent) {
        profileRuns(data, profileEdges).fold(mutableListOf<Pair<Color, List<ProfilePoint>>>()) { out, run ->
            val category = profileEdges.getOrNull(run.edgeIndex)?.let { getEdgeCategory(profile, it) }
            val color = if (category == null || category.group == "unknown") accent else cssColor(category.color)
            if (out.lastOrNull()?.first == color) out[out.size - 1] = color to (out.last().second + run.points.drop(1)) else out += color to run.points
            out
        }
    }
    val description = t("library.routeInsights.chart")
    val value = range?.let { "${formatElevation(it.first, metric)} – ${formatElevation(it.second, metric)}" }.orEmpty()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontFeatureSettings = "tnum")
    val grid = MaterialTheme.colorScheme.outlineVariant
    val marker = cssColor(getTravelModeColor(mode))
    val ring = MaterialTheme.colorScheme.surface
    val labels = remember(range, metric, labelStyle) {
        range?.let { (lo, hi) -> measurer.measure(formatElevation(hi, metric), labelStyle) to measurer.measure(formatElevation(lo, metric), labelStyle) }
    }
    val density = LocalDensity.current
    val gutter = with(density) { ((labels?.let { maxOf(it.first.size.width, it.second.size.width) } ?: 0) + 6.dp.roundToPx()).toDp() }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(CHART_HEIGHT)) {
            val plotPx = with(density) { (maxWidth - gutter).toPx() }
            Canvas(
                Modifier.fillMaxWidth().height(CHART_HEIGHT)
                    .semantics { contentDescription = description; stateDescription = value }
                    .pointerInput(length, plotPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            onScrub((down.position.x / plotPx).coerceIn(0f, 1f) * length)
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                onScrub((change.position.x / plotPx).coerceIn(0f, 1f) * length)
                                change.consume()
                            } while (change.pressed)
                            onScrub(null)
                        }
                    },
            ) {
                fun x(d: Double) = (d / length * plotPx).toFloat()
                fun y(e: Double) = (size.height - (e - low) / (high - low) * size.height).toFloat()
                if (range != null && labels != null) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
                    for ((e, label) in listOf(range.second to labels.first, range.first to labels.second)) {
                        drawLine(grid, Offset(0f, y(e)), Offset(plotPx, y(e)), 0.5.dp.toPx(), pathEffect = dash)
                        drawText(label, topLeft = Offset(plotPx + 6.dp.toPx(), (y(e) - label.size.height / 2f).coerceIn(0f, size.height - label.size.height)))
                    }
                }
                climbs.forEachIndexed { index, climb ->
                    val picked = index == selectedClimb
                    val left = x(climb.startDistance)
                    val width = maxOf(1f, x(climb.endDistance) - left)
                    drawRect(bandColor.copy(alpha = if (picked) 0.12f else 0.04f), Offset(left, 0f), androidx.compose.ui.geometry.Size(width, size.height))
                    val label = categoryLabel(climb, t) ?: return@forEachIndexed
                    if (width < 18.dp.toPx()) return@forEachIndexed
                    val text = measurer.measure(label, bandLabelStyle.copy(color = if (picked) bandColor else bandColor.copy(alpha = 0.6f)))
                    drawText(text, topLeft = Offset(left + (width - text.size.width) / 2f, 4.dp.toPx()))
                }
                for ((color, points) in runs) {
                    val line = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p.distance), y(p.elevation)) else lineTo(x(p.distance), y(p.elevation)) } }
                    val fill = Path().apply {
                        addPath(line)
                        lineTo(x(points.last().distance), size.height)
                        lineTo(x(points.first().distance), size.height)
                        close()
                    }
                    drawPath(fill, color.copy(alpha = 0.2f))
                    drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                scrub?.let { at ->
                    drawLine(rule, Offset(x(at), 0f), Offset(x(at), size.height), 1.dp.toPx())
                    nearestPoint(data, at)?.let { point ->
                        val center = Offset(x(point.distance), y(point.elevation))
                        drawCircle(marker, 5.dp.toPx(), center)
                        drawCircle(ring, 2.dp.toPx(), center)
                    }
                }
            }
            // Above the chart, over the hidden header, following the finger.
            scrub?.let { distance ->
                Callout(distance, data, profiles, edges, metric, t, Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(0, 0) {
                        val centre = (distance / length * plotPx).toFloat()
                        val left = (centre - placeable.width / 2f).coerceIn(0f, maxOf(0f, plotPx - placeable.width)).roundToInt()
                        placeable.place(left, -placeable.height - 4.dp.roundToPx())
                    }
                })
            }
        }
        Row(Modifier.fillMaxWidth().padding(end = gutter)) {
            Text("0", style = labelStyle)
            Spacer(Modifier.weight(1f))
            Text(formatDistance(length, metric), style = labelStyle)
        }
    }
}

/** The scrubbed point: distance and elevation, then each profile's category there. */
@Composable
private fun Callout(
    distance: Double,
    data: List<ProfilePoint>,
    profiles: List<RouteProfileType>,
    edges: List<RouteEdgeSegment>,
    metric: Boolean,
    t: app.parchment.lib.i18n.Translate,
    modifier: Modifier,
) {
    Surface(modifier, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 2.dp) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                nearestPoint(data, distance)?.let { Text(formatElevation(it.elevation, metric), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")) }
                Text(formatDistance(distance, metric), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            for (tab in profiles) {
                val tabEdges = edgesForProfile(tab, edges, data)
                val edge = tabEdges.getOrNull(findEdgeIndex(tabEdges, distance)) ?: continue
                val category = getEdgeCategory(tab, edge)
                if (category.group == "unknown") continue
                val grade = edge.averageSlope?.takeIf { tab == RouteProfileType.Incline }
                    ?.let { " · " + (if (it > 0) "+" else "") + "%.1f%%".format(it) }.orEmpty()
                Dot(cssColor(category.color), t(category.labelKey) + grade)
            }
        }
    }
}

@Composable
private fun Dot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Figures(data: List<ProfilePoint>, surfaces: List<SurfaceShare>, metric: Boolean, t: app.parchment.lib.i18n.Translate) {
    elevationRange(data)?.let { (low, high) ->
        Row(Modifier.fillMaxWidth()) {
            Figure(t("library.routeInsights.highest"), formatElevation(high, metric))
            Figure(t("library.routeInsights.lowest"), formatElevation(low, metric))
            Figure(t("library.routeInsights.steepest"), "${maxGrade(data).roundToInt()}%")
        }
    }
    if (surfaces.isEmpty()) return
    val colors = mapOf(
        SurfaceKind.Paved to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        SurfaceKind.Unpaved to cssColor("#f59e0b"),
        SurfaceKind.Unknown to MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
    )
    fun share(s: SurfaceShare) = t("library.routeInsights.share", mapOf(
        "percent" to "${maxOf(1, (s.share * 100).roundToInt())}%",
        "surface" to t("library.routeInsights.surfaces.${s.kind.id}").lowercase(),
    ))
    val description = surfaces.joinToString(", ", transform = ::share)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).semantics { contentDescription = description }) {
            val full = maxWidth
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                surfaces.forEach { Box(Modifier.width(full * it.share.toFloat()).height(6.dp).background(colors.getValue(it.kind))) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            surfaces.forEach { Dot(colors.getValue(it.kind), share(it)) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Figure(label: String, value: String) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
