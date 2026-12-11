package app.parchment.components.library.routes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.directions.cumulativeDistances
import app.parchment.lib.directions.detectClimbs
import app.parchment.lib.directions.elevationProfile
import app.parchment.lib.directions.sliceAlong
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.units.formatDistance
import app.parchment.lib.units.formatElevation
import app.parchment.router.LocalMapCanvasState
import app.parchment.stores.UnitSystem
import app.parchment.types.GeometryBounds
import kotlin.math.roundToInt

/** `RouteClimbList.vue` as a list section: picking a climb shades it on the chart, glows it on the map and frames it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RouteClimbList(geometry: List<List<Double>>, elevation: List<Double>?, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val store = container.routeInsightsStore
    val map = LocalMapCanvasState.current
    val t = rememberTranslate()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = unitSystem == UnitSystem.Metric
    val distances = remember(geometry) { cumulativeDistances(geometry) }
    val climbs = remember(geometry, elevation) { detectClimbs(elevationProfile(geometry, elevation)) }
    val selected by store.selectedClimb.collectAsStateWithLifecycle()

    LaunchedEffect(geometry) { store.selectedClimb.value = null }
    LaunchedEffect(selected, climbs) {
        val climb = selected?.let(climbs::getOrNull)
        val stretch = climb?.let { sliceAlong(geometry, distances, it.startDistance, it.endDistance) }
        store.highlight.value = stretch
        if (stretch != null) map.fitBounds(GeometryBounds(stretch.minOf { it[1] }, stretch.minOf { it[0] }, stretch.maxOf { it[1] }, stretch.maxOf { it[0] }), 22.0)
    }
    if (climbs.isEmpty()) return

    Column(modifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        ListSubheader(t("library.routeInsights.climbs"))
        climbs.forEachIndexed { index, climb ->
            SegmentedListItem(
                selected = index == selected,
                onClick = { store.selectedClimb.value = index.takeIf { it != selected } },
                shapes = ListItemDefaults.segmentedShapes(index, climbs.size),
                supportingContent = {
                    Text(t("library.routeInsights.climbDetail", mapOf(
                        "gain" to formatElevation(climb.gain, metric),
                        "grade" to "${climb.maxGrade.roundToInt()}%",
                        "distance" to formatDistance(climb.startDistance, metric),
                    )))
                },
                trailingContent = categoryLabel(climb, t)?.let { label -> { Text(label) } },
            ) {
                Text(t("library.routeInsights.climb", mapOf("distance" to formatDistance(climb.length, metric), "grade" to "%.1f%%".format(climb.averageGrade))))
            }
        }
    }
}

/** A list's section title, in Material's subheader style. */
@Composable
internal fun ListSubheader(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp))
}
