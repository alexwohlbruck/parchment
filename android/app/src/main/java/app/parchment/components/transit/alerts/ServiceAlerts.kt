package app.parchment.components.transit.alerts

import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.transit.departures.TransitAlerts
import app.parchment.components.ui.DisclosureContent
import app.parchment.lib.directions.formatClock
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.AlertFormats
import app.parchment.lib.transit.AlertTone
import app.parchment.lib.transit.alertLabel
import app.parchment.lib.transit.alertTiming
import app.parchment.lib.transit.alertTone
import app.parchment.lib.transit.alertWhen
import app.parchment.types.ServiceAlert
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Past this many, the notices fold behind a count. */
private const val NOTICES_SHOWN = 3

/** A scheduled change's chip width. */
private val CHIP_WIDTH = 190.dp

/**
 * Every alert affecting what the caller shows, in three tiers (`ServiceAlerts.vue`): disruptions in effect as tinted
 * rows, notices in effect as one line each folding past three, and scheduled work behind a quiet toggle as a row of
 * cards. One alert is open at a time, its card under the row it belongs to. Nothing shows with no alerts.
 */
@Composable
fun ServiceAlerts(alerts: TransitAlerts, now: Instant, title: String?, openUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val formats = rememberAlertFormats()
    val ordered = alerts.inEffect + alerts.upcoming
    if (ordered.isEmpty()) return
    val disruptions = alerts.inEffect.filter { alertTone(it) != AlertTone.Info }
    val notices = alerts.inEffect.filter { alertTone(it) == AlertTone.Info }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var allNotices by rememberSaveable { mutableStateOf(false) }
    var scheduled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ordered.map { it.id }) { if (ordered.none { it.id == openId }) openId = null }
    fun toggle(alert: ServiceAlert) {
        openId = if (openId == alert.id) null else alert.id
    }
    fun whenOf(alert: ServiceAlert) = alertWhen(alert, now, t, formats)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        disruptions.forEach { alert ->
            DisruptionRow(alert, whenOf(alert), alert.id == openId) { toggle(alert) }
            DisclosureContent(alert.id == openId) { AlertCard(alert, now, openUrl) }
        }
        if (notices.isNotEmpty()) {
            Column {
                (if (allNotices) notices else notices.take(NOTICES_SHOWN)).forEach { alert ->
                    NoticeRow(alert, whenOf(alert)) { toggle(alert) }
                    DisclosureContent(alert.id == openId) { AlertCard(alert, now, openUrl) }
                }
                if (notices.size > NOTICES_SHOWN) {
                    FoldToggle(
                        if (allNotices) t("place.transit.alerts.showLess") else t.plural("place.transit.alerts.moreNotices", notices.size - NOTICES_SHOWN),
                        allNotices,
                    ) {
                        allNotices = !allNotices
                        if (!allNotices && notices.drop(NOTICES_SHOWN).any { it.id == openId }) openId = null
                    }
                }
            }
        }
        if (alerts.upcoming.isNotEmpty()) {
            FoldToggle(t.plural("place.transit.alerts.scheduledCount", alerts.upcoming.size), scheduled) {
                scheduled = !scheduled
                if (!scheduled && alerts.upcoming.any { it.id == openId }) openId = null
            }
            DisclosureContent(scheduled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                        items(alerts.upcoming, key = { it.id }) { alert -> ScheduledChip(alert, whenOf(alert), alert.id == openId) { toggle(alert) } }
                    }
                    alerts.upcoming.firstOrNull { it.id == openId }?.let { AlertCard(it, now, openUrl) }
                }
            }
        }
    }
}

/** The tone's colours from the theme: severe on the error container, warning on the tertiary one. */
@Composable
private fun toneColors(tone: AlertTone): Pair<Color, Color> = when (tone) {
    AlertTone.Severe -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    AlertTone.Warning -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    AlertTone.Info -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface
}

@Composable
private fun DisruptionRow(alert: ServiceAlert, whenText: String?, expanded: Boolean, onToggle: () -> Unit) {
    val t = rememberTranslate()
    val (container, content) = toneColors(alertTone(alert))
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.clickable(role = Role.Button, onClick = onToggle).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(alertLabel(alert, t), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    whenText?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                }
                Text(alert.header, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.size(18.dp).rotate(turn))
        }
    }
}

/** "Label · when — header" in one line. */
@Composable
private fun NoticeRow(alert: ServiceAlert, whenText: String?, onToggle: () -> Unit) {
    val t = rememberTranslate()
    val lead = listOfNotNull(alertLabel(alert, t), whenText).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(
            "$lead — ${alert.header}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FoldToggle(text: String, open: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "fold")
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = Modifier.size(18.dp).rotate(turn))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ScheduledChip(alert: ServiceAlert, whenText: String?, selected: Boolean, onClick: () -> Unit) {
    val t = rememberTranslate()
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Card(onClick = onClick, border = border, modifier = Modifier.width(CHIP_WIDTH), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_schedule), contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(alertLabel(alert, t), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                whenText?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            }
            Text(alert.header, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One alert in full: the header in its tone, the description with its breaks, and when it was posted or runs. */
@Composable
private fun AlertCard(alert: ServiceAlert, now: Instant, openUrl: (String) -> Unit) {
    val t = rememberTranslate()
    val tone = alertTone(alert)
    val headerColor = when (tone) {
        AlertTone.Severe -> MaterialTheme.colorScheme.error
        AlertTone.Warning -> MaterialTheme.colorScheme.tertiary
        AlertTone.Info -> MaterialTheme.colorScheme.onSurface
    }
    val date = rememberAlertDate()
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(alert.header, style = MaterialTheme.typography.titleSmall, color = headerColor)
            alert.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            val footer = listOfNotNull(alert.category, alertTiming(alert, now, t, date))
            if (footer.isNotEmpty() || alert.url != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (footer.isNotEmpty()) {
                        Text(footer.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    }
                    alert.url?.let { url ->
                        TextButton(onClick = { openUrl(url) }) {
                            Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(t("place.transit.alerts.moreInfo"), modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberAlertFormats(): AlertFormats {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val use24Hour = DateFormat.is24HourFormat(context)
    return remember(locale, use24Hour) {
        val zone = ZoneId.systemDefault()
        val weekday = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEE"), locale)
        val monthDay = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMd"), locale)
        AlertFormats({ formatClock(it, use24Hour) }, { weekday.format(it.atZone(zone)) }, { monthDay.format(it.atZone(zone)) })
    }
}

/** A date the rider can place, with the year once it isn't this one. */
@Composable
private fun rememberAlertDate(): (Instant) -> String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val skeleton = if (DateFormat.is24HourFormat(context)) "MMMdHHmm" else "MMMdhmma"
    return remember(locale, skeleton) {
        val zone = ZoneId.systemDefault()
        val thisYear = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
        val withYear = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "y$skeleton"), locale)
        val year = java.time.Year.now(zone).value
        return@remember { at: Instant -> (if (at.atZone(zone).year == year) thisYear else withYear).format(at.atZone(zone)) }
    }
}

/** The worst alert on a route, as a small mark in its tone beside the route's name. */
@Composable
fun ServiceAlertBadge(alert: ServiceAlert, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val tint = when (alertTone(alert)) {
        AlertTone.Severe -> MaterialTheme.colorScheme.error
        AlertTone.Warning -> MaterialTheme.colorScheme.tertiary
        AlertTone.Info -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(painterResource(R.drawable.ic_warning), contentDescription = alertLabel(alert, t), tint = tint, modifier = modifier.size(16.dp))
}
