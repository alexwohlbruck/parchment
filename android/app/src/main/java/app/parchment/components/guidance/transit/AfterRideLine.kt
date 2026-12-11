package app.parchment.components.guidance.transit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.lib.guidance.AfterRide
import app.parchment.lib.guidance.afterRide
import app.parchment.lib.guidance.afterRideSegment
import app.parchment.lib.guidance.afterRideText
import app.parchment.lib.guidance.rideDuration
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.StationGuidanceWriter
import app.parchment.types.TimelineSegment

/** The web's `AfterRide`: what to do once off ride [index] (change lines, walk out, or arrive), and "I got off". */
@Composable
fun AfterRideLine(segments: List<TimelineSegment>, index: Int, onAlight: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val after = remember(segments, index) { afterRide(segments.map(::afterRideSegment), index) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            when (after) {
                is AfterRide.Transfer -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Muted(t("guidance.transit.after.change"))
                        RouteBullet(after.line.name, after.line.color, after.line.textColor)
                        after.line.toward?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    val note = after.transfer?.let { transfer ->
                        val (kind, parts) = StationGuidanceWriter(t).transferParts(transfer)
                        (listOf(kind) + parts).joinToString(" · ")
                    } ?: after.walkSec?.let { t("guidance.transit.after.walkFirst", mapOf("duration" to rideDuration(it, t))) }
                    note?.let { Muted(it) }
                }
                null -> Unit
                else -> {
                    afterRideText(after, t)?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    val exit = (after as? AfterRide.Walk)?.exit
                    if (exit != null) Muted(t("guidance.transit.after.exit", mapOf("exit" to exit)))
                }
            }
        }
        CardOutlinedButton(t("guidance.transit.gotOff"), onClick = onAlight)
    }
}
