package app.parchment.components.transit.departures

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.StationRouteBullet
import app.parchment.components.transit.bullets.rememberOpenTransitLine
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.StationLine
import app.parchment.lib.units.formatDistance
import app.parchment.types.Coordinates
import java.time.Instant

/**
 * Lines reached from this station without boarding one that calls here (`StationTransfers.vue`): each connecting
 * station with its own board, then published transfers no board covers, then nearby lines with their walking
 * distance in the app's units. A station opens when it knows where it is.
 */
@Composable
fun StationTransfers(
    stations: List<TransferStation>,
    lines: List<StationLine>,
    at: Coordinates?,
    now: Instant,
    format: BoardFormat,
    metric: Boolean,
    onOpenStation: (TransferStation) -> Unit,
    modifier: Modifier = Modifier,
    feedId: String? = null,
) {
    val t = rememberTranslate()
    val openLine = rememberOpenTransitLine()
    val withTimes = stations.flatMap { station -> station.groups.map { it.route.id } }.toSet()
    val uncovered = lines.filter { it.route.via == "transfer" && it.route.id !in withTimes }
    val nearby = lines.filter { it.route.via == "nearby" }
    val hasTransfers = stations.isNotEmpty() || uncovered.isNotEmpty()
    if (!hasTransfers && nearby.isEmpty()) return

    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (hasTransfers) {
            SectionTitle(t("place.transit.transfers"))
            stations.forEach { station ->
                val opens = station.osm != null || (station.lat != null && station.lng != null)
                Row(
                    Modifier
                        .heightIn(min = 40.dp)
                        .then(if (opens) Modifier.clickable(role = Role.Button) { onOpenStation(station) } else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(station.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (opens) Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
                station.groups.forEach { group ->
                    group.directions.forEach { direction ->
                        val feed = station.feedId ?: feedId
                        DepartureRow(
                            group.route, direction.headsign, direction.departures, at, now, format, laterCount = 1,
                            onClick = direction.departures.firstOrNull()?.let { { openLine.departure(feed, it.departure) } },
                        )
                    }
                }
            }
            uncovered.forEach { line -> LineRow(line, at, onClick = { openLine(feedId, line.route.id, null) }) }
        }
        if (nearby.isNotEmpty()) {
            SectionTitle(t("place.transit.nearby"))
            nearby.forEach { line ->
                LineRow(line, at, onClick = { openLine(feedId, line.route.id, null) }) {
                    line.route.distanceM?.let { Text(formatDistance(it, metric), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
}

/** A line with no times: its bullet and name, and an optional trailing note. */
@Composable
private fun LineRow(line: StationLine, at: Coordinates?, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.widthIn(min = BULLET_SLOT), contentAlignment = Alignment.CenterStart) { StationRouteBullet(line.route, at, size = BulletSize.Md) }
        Text(
            line.route.longName?.ifEmpty { null } ?: line.route.shortName.orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}
