package app.parchment.components.transit.departures

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.transit.alerts.ServiceAlertBadge
import app.parchment.components.transit.alerts.ServiceAlerts
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.StationRouteBullet
import app.parchment.components.transit.bullets.rememberOpenTransitLine
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.safeHref
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.RouteGroup
import app.parchment.lib.transit.alertsFor
import app.parchment.lib.transit.filterSkippedDepartures
import app.parchment.lib.transit.transferLinesOf
import app.parchment.lib.transit.worstAlert
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitStopInfo
import java.time.Instant

/** Runs past the first two a direction lists as muted times, before "+n more". */
private const val MORE_RUNS_FROM = 8

/**
 * The Departures tab (`StopDeparturesTab.vue`): the stop code, the closed-for-today note, the stop's alerts, each
 * route under a divider with two runs per direction and the later ones muted, "Show later departures", then the
 * transfers, the operator and Transitland. [later] holds the 24-hour board once asked for, which replaces the
 * opening one.
 */
@Composable
fun StopDeparturesTab(
    info: TransitStopInfo,
    later: LaterDepartures,
    now: Instant,
    metric: Boolean,
    onLoadLater: () -> Unit,
    onOpenStation: (TransferStation) -> Unit,
    openUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val format = rememberBoardFormat()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val raw = later.departures ?: info.departures
    val query = remember(info.feedId, info.stopId, raw) {
        val feed = info.feedId
        val stop = info.stopId
        if (feed == null || stop == null) null
        else AlertQuery(feed, routeIds = raw.map { it.route.id }.filter { it.isNotEmpty() }.distinct(), stopIds = listOf(stop), includeUpcoming = true)
    }
    val alerts = rememberTransitAlerts(query, now)
    val departures = remember(raw, alerts) { filterSkippedDepartures(raw, alerts.inEffect, listOf(info.stopId, info.parentStation)) }
    val (groups, stations) = rememberStopBoard(info, departures, now, format)
    val countdowns = rememberDepartureCountdowns(info.name, info.at)
    val closedForToday = groups.isNotEmpty() && groups.all { group -> group.directions.all { it.departures.firstOrNull()?.dayLabel != null } }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        info.code?.ifEmpty { null }?.let { Text(t("place.transit.stopCode", mapOf("code" to it)), style = MaterialTheme.typography.bodySmall, color = muted) }
        if (closedForToday) {
            Text(
                t("place.transit.noMoreToday"),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        ServiceAlerts(alerts, now, t("place.transit.alerts.atThisStop"), openUrl)
        if (groups.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(R.drawable.ic_schedule), contentDescription = null, tint = muted, modifier = Modifier.size(40.dp))
                Text(t("place.transit.noUpcomingDepartures"), style = MaterialTheme.typography.bodyMedium, color = muted, textAlign = TextAlign.Center)
                Text(t("place.transit.checkBackLater"), style = MaterialTheme.typography.bodySmall, color = muted, textAlign = TextAlign.Center)
            }
        } else {
            Column {
                groups.forEachIndexed { i, group ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    RouteSection(group, info.at, info.feedId, now, format, worstAlert(alertsFor(alerts.inEffect, routeId = group.route.id)), countdowns)
                }
            }
            if (info.hasMore == true && later.departures == null) {
                OutlinedButton(onClick = onLoadLater, enabled = !later.loading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (later.loading) t("place.transit.loadingMore") else t("place.transit.showLaterDepartures"))
                }
            }
        }
        StationTransfers(stations, transferLinesOf(info.routes), info.at, now, format, metric, onOpenStation, feedId = info.feedId)
        Column {
            HorizontalDivider(Modifier.padding(bottom = 4.dp))
            departures.firstOrNull()?.agency?.let { agency ->
                val name = agency.name?.ifEmpty { null } ?: return@let
                val href = safeHref(agency.url)
                Text(
                    t("place.transit.operatedBy", mapOf("agency" to name)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (href != null) MaterialTheme.colorScheme.primary else muted,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .then(if (href != null) Modifier.clickable(role = Role.Button) { openUrl(href) } else Modifier)
                        .padding(vertical = 10.dp),
                )
            }
            info.onestopId?.ifEmpty { null }?.let { onestop ->
                TextButton(onClick = { openUrl("https://www.transit.land/stops/$onestop") }) {
                    Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(t("place.transit.viewOnTransitland"), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

/** A route's heading with its worst alert, then each direction's next two runs and the later ones muted. */
@Composable
private fun RouteSection(
    group: RouteGroup,
    at: Coordinates?,
    feedId: String?,
    now: Instant,
    format: BoardFormat,
    alert: ServiceAlert?,
    countdowns: DepartureCountdowns?,
) {
    val t = rememberTranslate()
    val openLine = rememberOpenTransitLine()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // A line running one way with nothing to warn about is one row, as Google Maps lists it; the heading only groups directions.
    val compact = group.directions.size == 1 && alert == null
    Column {
        if (!compact) Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { openLine(feedId, group.route.id, null) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StationRouteBullet(group.route, at, size = BulletSize.Md)
            Text(
                group.route.longName?.ifEmpty { null } ?: group.route.shortName.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            alert?.let { ServiceAlertBadge(it) }
        }
        group.directions.forEach { direction ->
            val first = direction.departures.firstOrNull()
            RefreshCountdown(countdowns, group.route, direction.headsign, first)
            DepartureRow(
                group.route, direction.headsign, direction.departures, at, now, format, laterCount = 1, showRoute = compact,
                onClick = first?.let { { openLine.departure(feedId, it.departure) } },
                onCountdown = first?.let { run -> countdowns?.let { { it.track(group.route, direction.headsign, run) } } },
            )
            val rest = direction.departures.drop(2)
            if (rest.isNotEmpty()) {
                val shown = rest.take(MORE_RUNS_FROM - 2).joinToString(", ") { run -> listOfNotNull(run.dayLabel, format.time(run.departure)).joinToString(" ") }
                val more = (direction.departures.size - MORE_RUNS_FROM).takeIf { it > 0 }?.let { t("place.transit.moreRuns", mapOf("n" to it.toString())) }
                Box(Modifier.padding(start = if (compact) BULLET_SLOT + 12.dp else 0.dp, bottom = 6.dp)) {
                    Text(listOfNotNull(shown, more).joinToString("  "), style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
    }
}
