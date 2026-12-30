package app.parchment.components.transit.departures

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.transit.bullets.rememberOpenTransitLine
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.transferLinesOf
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitStopInfo
import java.time.Instant

/**
 * The departures section in a stop's Overview (`PlaceTransitCard.vue`), as Google Maps' station sheet lists them: a
 * "Departures" header opening the tab, a row per route and direction with up to three runs, the transfers, and who
 * provides the times.
 */
@Composable
fun PlaceTransitCard(
    info: TransitStopInfo,
    departures: List<TransitDeparture>,
    now: Instant,
    metric: Boolean,
    onOpenTab: () -> Unit,
    onOpenStation: (TransferStation) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val format = rememberBoardFormat()
    val (groups, stations) = rememberStopBoard(info, departures, now, format, limit = 3)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val openLine = rememberOpenTransitLine()
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onOpenTab),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(t("place.transit.departures"), style = MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = muted, modifier = Modifier.size(20.dp))
        }
        if (groups.isEmpty()) {
            Text(t("place.transit.noUpcomingDepartures"), style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(vertical = 12.dp))
        }
        val countdowns = rememberDepartureCountdowns(info.name, info.at)
        groups.forEach { group ->
            group.directions.forEach { direction ->
                val first = direction.departures.firstOrNull()
                RefreshCountdown(countdowns, group.route, direction.headsign, first)
                DepartureRow(
                    group.route, direction.headsign, direction.departures, info.at, now, format,
                    onClick = first?.let { { openLine.departure(info.feedId, it.departure) } },
                    onCountdown = first?.let { run -> countdowns?.let { { it.track(group.route, direction.headsign, run) } } },
                )
            }
        }
        StationTransfers(stations, transferLinesOf(info.routes), info.at, now, format, metric, onOpenStation, feedId = info.feedId)
        departures.firstOrNull()?.agency?.name?.ifEmpty { null }?.let { agency ->
            HorizontalDivider(Modifier.padding(top = 8.dp))
            Text(
                t("place.transit.providedBy", mapOf("agency" to agency)),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
