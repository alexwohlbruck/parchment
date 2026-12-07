package app.parchment.components.guidance.transit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.lib.directions.formatClock
import app.parchment.lib.guidance.PlannedTrip
import app.parchment.lib.guidance.RecoveryPlan
import app.parchment.lib.guidance.lineSequence
import app.parchment.lib.guidance.rideDuration
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationCompact
import app.parchment.stores.guidance.RecoveryView
import java.time.Instant
import kotlin.math.max

private typealias Plan = RecoveryPlan<PlannedTrip>

/**
 * The web's `MissedRecovery` under the missed card: finding the next way, the line's next run taken for you with a
 * clearly sooner plan beside it, or the plans to choose from; and Other routes.
 */
@Composable
fun MissedRecoveryCard(view: RecoveryView, nowMs: Double, use24Hour: Boolean, onTake: (Plan) -> Unit, onOtherRoutes: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    fun clock(ms: Double) = formatClock(Instant.ofEpochMilli(ms.toLong()), use24Hour)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val tnum = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (view) {
                RecoveryView.Pending -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(min = 32.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(t("guidance.recovery.finding"), style = tnum, color = muted)
                }
                is RecoveryView.Retimed -> {
                    val better = view.better
                    if (better != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(t("guidance.recovery.take", mapOf("lines" to lines(better, t), "stop" to boarding(better))), style = MaterialTheme.typography.titleSmall)
                                Text(t("guidance.recovery.arrive", mapOf("time" to clock(better.arrivalMs))), style = tnum, color = muted)
                            }
                            Button(onClick = { onTake(better) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("guidance.recovery.switch")) }
                        }
                        Text(t("guidance.recovery.orWait", mapOf("line" to view.line, "time" to clock(view.arrivalMs))), style = tnum, color = muted)
                    } else {
                        val arrive = t("guidance.recovery.arrive", mapOf("time" to clock(view.arrivalMs))).let {
                            if (view.delayMs >= 60_000) "$it (${t("guidance.recovery.later", mapOf("duration" to rideDuration(view.delayMs / 1000, t)))})" else it
                        }
                        val lead = formatDurationCompact(max(0.0, (view.departureMs - nowMs) / 1000))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t("guidance.recovery.next", mapOf("line" to view.line, "duration" to lead)), style = MaterialTheme.typography.titleSmall)
                                Text(arrive, style = tnum, color = muted)
                            }
                            TextButton(onClick = onOtherRoutes, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("guidance.recovery.otherRoutes")) }
                        }
                    }
                }
                is RecoveryView.Choose -> Column {
                    view.options.forEachIndexed { i, plan ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onTake(plan) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                rides(plan).forEach { ride -> ride.lineName?.let { RouteBullet(it, ride.lineColor, ride.lineTextColor) } }
                            }
                            Text(
                                t("guidance.recovery.fromAt", mapOf("stop" to boarding(plan), "time" to clock(plan.departureMs))),
                                style = tnum,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                t("guidance.recovery.arrive", mapOf("time" to clock(plan.arrivalMs))),
                                style = tnum.copy(fontWeight = FontWeight.Medium),
                                color = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            if (view != RecoveryView.Pending && !(view is RecoveryView.Retimed && view.better == null)) {
                TextButton(onClick = onOtherRoutes, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("guidance.recovery.otherRoutes")) }
            }
        }
    }
}

private fun rides(plan: Plan) = plan.itinerary.trip.segments.filter { it.mode == "transit" }

private fun boarding(plan: Plan) = plan.itinerary.segments.firstOrNull { it.mode == "transit" }?.departureStop?.name.orEmpty()

private fun lines(plan: Plan, t: Translate) = lineSequence(rides(plan).map { it.lineName.orEmpty() }, t)
