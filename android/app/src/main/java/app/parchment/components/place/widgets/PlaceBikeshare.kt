package app.parchment.components.place.widgets

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import app.parchment.R
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.map.layers.plural
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.lib.time.formatTimeAgo
import app.parchment.types.BikeshareStatus
import java.time.Instant
import kotlinx.coroutines.delay

private data class Stat(val key: String, val icon: Int, val count: Int, val label: String, val accent: Boolean)

/**
 * The web's `PlaceBikeshare`: live vehicles and free docks side by side, then any warning, how fresh the counts
 * are and the network.
 */
@Composable
fun PlaceBikeshare(status: BikeshareStatus, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val now by produceState(Instant.now()) {
        while (true) {
            delay(60_000)
            value = Instant.now()
        }
    }
    val bikes = status.bikesAvailable + status.ebikesAvailable
    val stats = buildList {
        if (status.scootersAvailable > 0 && bikes == 0) {
            add(Stat("scooters", R.drawable.ic_electric_bolt, status.scootersAvailable, t.plural("place.bikeshare.scooters", status.scootersAvailable), true))
        } else {
            add(Stat("bikes", R.drawable.ic_pedal_bike, status.bikesAvailable, t.plural("place.bikeshare.bikes", status.bikesAvailable), true))
            if (status.ebikesAvailable > 0) add(Stat("ebikes", R.drawable.ic_electric_bolt, status.ebikesAvailable, t.plural("place.bikeshare.ebikes", status.ebikesAvailable), true))
        }
        add(Stat("docks", R.drawable.ic_local_parking, status.docksAvailable, t.plural("place.bikeshare.docks", status.docksAvailable), false))
    }
    val warning = when {
        !status.isRenting && !status.isReturning -> t("place.bikeshare.outOfService", emptyMap())
        !status.isRenting -> t("place.bikeshare.notRenting", emptyMap())
        !status.isReturning -> t("place.bikeshare.noOpenDocks", emptyMap())
        else -> null
    }
    val updated = status.lastReported
        ?.let { runCatching { Instant.parse(it) }.getOrNull() }
        ?.let { t("place.bikeshare.updated", mapOf("time" to formatTimeAgo(it, t, now))) }
    val network = status.systemName?.takeIf { it.isNotEmpty() } ?: status.operator?.takeIf { it.isNotEmpty() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        run {
            Row {
                stats.forEach { stat ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(painterResource(stat.icon), contentDescription = null, tint = if (stat.accent) MaterialTheme.colorScheme.primary else muted, modifier = Modifier.size(20.dp))
                        AnimatedContent(stat.count, label = stat.key) { count ->
                            Text(count.toString(), style = MaterialTheme.typography.displaySmall, color = if (count == 0) muted else MaterialTheme.colorScheme.onSurface)
                        }
                        Text(stat.label, style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                }
            }
            if (warning != null || updated != null || network != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val parts = mutableListOf<@Composable () -> Unit>()
                        warning?.let {
                            parts += {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    Text(it, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        updated?.let { parts += { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) } }
                        network?.let { parts += { Text(it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                        parts.forEachIndexed { i, part ->
                            if (i > 0) Text("·", style = MaterialTheme.typography.bodySmall, color = muted)
                            part()
                        }
                    }
                }
            }
        }
    }
}
