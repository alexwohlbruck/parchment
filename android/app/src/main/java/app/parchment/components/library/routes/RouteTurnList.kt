package app.parchment.components.library.routes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.directions.ManeuverIcon
import app.parchment.lib.directions.cumulativeDistances
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.directions.routeCues
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.units.formatDistance
import app.parchment.router.LocalMapCanvasState
import app.parchment.stores.UnitSystem
import app.parchment.types.GeometryBounds
import kotlinx.serialization.json.JsonObject

/** `RouteCueSheet.vue` as a list section: the turns, collapsed, each showing its spot on the map when tapped. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RouteTurnList(geometry: List<List<Double>>, segments: List<JsonObject>, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val store = container.routeInsightsStore
    val map = LocalMapCanvasState.current
    val t = rememberTranslate()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = unitSystem == UnitSystem.Metric
    val cues = remember(geometry, segments) { routeCues(segments, cumulativeDistances(geometry)) }
    var open by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(geometry) { store.pinned.value = null }
    if (cues.isEmpty()) return

    val count = 1 + if (open) cues.size else 0
    val toggleLabel = t(if (open) "general.collapse" else "general.expand")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            onClick = { open = !open },
            shapes = ListItemDefaults.segmentedShapes(0, count),
            modifier = Modifier.semantics { onClick(label = toggleLabel, action = null) },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${cues.size}")
                    Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.rotate(if (open) 180f else 0f))
                }
            },
        ) {
            Text(t("library.routeInsights.turns"))
        }
        if (open) cues.forEachIndexed { index, cue ->
            SegmentedListItem(
                onClick = {
                    store.pinned.value = cue.coordinate
                    val (lng, lat) = cue.coordinate
                    map.fitBounds(GeometryBounds(lat, lng, lat, lng), 17.0)
                },
                shapes = ListItemDefaults.segmentedShapes(index + 1, count),
                leadingContent = { ManeuverIcon(maneuverKind(cue.type, cue.modifier), Modifier.size(24.dp), cue.exitNumber) },
                trailingContent = {
                    Column(horizontalAlignment = Alignment.End) {
                        if (index > 0) Text(formatDistance(cue.startDistance - cues[index - 1].startDistance, metric))
                        Text(
                            formatDistance(cue.startDistance, metric),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            ) {
                Text(cue.text)
            }
        }
    }
}
