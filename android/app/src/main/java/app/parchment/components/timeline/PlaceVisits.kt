package app.parchment.components.timeline

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.t
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.timeline.DurationWords
import app.parchment.lib.timeline.PlaceVisits
import app.parchment.lib.timeline.TimelineDays
import app.parchment.services.timeline.PlaceVisitRequest
import app.parchment.stores.integrations.IntegrationsStore
import app.parchment.types.Place
import app.parchment.types.PermissionId
import app.parchment.types.PlaceVisitHistory
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val TABULAR = "tnum"

/** The open place's visits request: only with a tracker, `location:sharing` and a centre; null sends nothing. */
@Composable
fun rememberPlaceVisitRequest(place: Place?): PlaceVisitRequest? {
    val container = LocalAppContainer.current
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    val geometry = place?.geometry?.value
    val allowed = container.timelineFixture ||
        (signedIn && (permissions.isEmpty() || PermissionId.LOCATION_SHARING.id in permissions) && IntegrationsStore.isLocationHistoryActive(records))
    return remember(allowed, geometry?.center, geometry?.bounds) { geometry?.takeIf { allowed }?.let { PlaceVisitRequest(it.center, it.bounds) } }
}

@Composable
private fun durationWords() = DurationWords(
    minutes = t("directions.duration.minutes"),
    hours = t("directions.duration.hours"),
    hourMinutes = t("directions.duration.hourMinutes"),
    hoursLong = t("directions.duration.hoursLong"),
    seconds = t("directions.duration.seconds"),
)

@Composable
private fun totalLabel(history: PlaceVisitHistory): String {
    val translate = rememberTranslate()
    return PlaceVisits.totalDuration(history.totalDuration, durationWords()) { n -> translate.translate("timeline.visits.days", mapOf("n" to n.toString()), n) }
}

private fun relative(iso: String?): String? = iso?.let(TimelineDays::parse)?.let {
    DateUtils.getRelativeTimeSpanString(it.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
}

private fun monthYear(iso: String?): String? = iso?.let(TimelineDays::parse)?.let {
    val locale = Locale.getDefault()
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMyyyy"), locale).format(it.atZone(ZoneId.systemDefault()))
}

/** "You've visited 12 times" in Overview: the last visit, since when, and the time spent there. */
@Composable
fun PlaceVisitsSummary(history: PlaceVisitHistory, onOpen: () -> Unit, side: Dp) {
    val second = listOfNotNull(
        relative(history.lastVisit)?.let { t("timeline.visits.lastVisit", mapOf("time" to it)) },
        monthYear(history.firstVisit)?.takeIf { history.totalVisits > 1 }?.let { t("timeline.visits.since", mapOf("date" to it)) },
        t("timeline.visits.total", mapOf("duration" to totalLabel(history))),
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onOpen).padding(horizontal = side, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_history), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(t("timeline.visits.count", mapOf("n" to history.totalVisits), count = history.totalVisits), style = MaterialTheme.typography.bodyLarge)
            Text(second, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A block the size of what's coming, while the first answer is pending. */
@Composable
fun PlaceVisitsPlaceholder(height: Dp, side: Dp) {
    Box(Modifier.fillMaxWidth().padding(horizontal = side).height(height).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)))
}

/** `PlaceVisitHistoryTab.vue`: the totals, then every visit by day under a rail, newest day first. Tapping one opens its day in Timeline. */
fun LazyListScope.placeVisitsTab(history: PlaceVisitHistory, side: Dp, shift: @Composable Modifier.() -> Modifier, onOpenDay: (String) -> Unit) {
    item(key = "visits-totals") { Box(Modifier.shift()) { VisitTotals(history, side) } }
    PlaceVisits.byDay(history.recentVisits).forEach { day ->
        item(key = "visits-day:${day.key}") {
            Box(Modifier.shift()) {
                VisitRail(side, dot = true) {
                    Text(TimelineDays.dayTitle(day.key, rememberTranslate(), withYear = true), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        items(day.visits, key = { "visit:${it.id}" }) { visit ->
            Box(Modifier.shift().clickable { onOpenDay(day.key) }) { VisitRow(visit, side) }
        }
    }
}

@Composable
private fun VisitTotals(history: PlaceVisitHistory, side: Dp) {
    Column(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(history.totalVisits.toString(), style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = TABULAR))
            Text(
                t("timeline.visits.unit", count = history.totalVisits),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Row(Modifier.fillMaxWidth()) {
            Fact(t("timeline.visits.lastVisitLabel"), relative(history.lastVisit))
            Fact(t("timeline.visits.sinceLabel"), monthYear(history.firstVisit))
            Fact(t("timeline.visits.totalTime"), totalLabel(history))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Fact(label: String, value: String?) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "—", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR))
    }
}

@Composable
private fun VisitRow(visit: app.parchment.types.PlaceVisitSummary, side: Dp) {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val times = listOfNotNull(TimelineDays.parse(visit.startTime), TimelineDays.parse(visit.endTime)).joinToString(" – ") { TimelineDays.timeLabel(it, is24) }
    VisitRail(side, dot = false) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(times, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = TABULAR), modifier = Modifier.weight(1f))
            Text(
                PlaceVisits.visitDuration(visit, durationWords(), Instant.now()),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A 24 dp gutter with the rail, and a ringed dot for a day. */
@Composable
private fun VisitRail(side: Dp, dot: Boolean, content: @Composable () -> Unit) {
    val rail = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val primary = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = side), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(24.dp).heightIn(min = 48.dp)
                .drawBehind { drawLine(rail, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth = 1.dp.toPx()) },
            contentAlignment = Alignment.Center,
        ) {
            if (dot) Box(Modifier.size(14.dp).background(surface, CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(10.dp).background(primary, CircleShape))
            }
        }
        Box(Modifier.weight(1f).padding(start = 12.dp)) { content() }
    }
}
