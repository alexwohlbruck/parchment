package app.parchment.components.guidance.transit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.trip.stationStepIcon
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.bannerDistance
import app.parchment.lib.guidance.progressView
import app.parchment.lib.guidance.rideDuration
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.StationGuidanceWriter
import app.parchment.stores.guidance.StationGuide

/**
 * The web's `StationStepCard`: one in-station step at a time, with its floor change, how far it has to go or when it
 * moves on by itself, and Next. The pedometer and barometer advance it too.
 */
@Composable
fun StationStepCard(guide: StationGuide, nowMs: Double, metric: Boolean, onNext: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val writer = StationGuidanceWriter(t)
    val view = progressView(guide.progress, guide.target, nowMs)
    val step = view.step
    val text = writer.stepText(guide.target.walk.steps, view.index, guide.target.spot)
    val level = writer.levelChangeText(step.levelChange)
    val landmark = step.landmark?.takeUnless { it in step.instruction }
    val pace = view.metresLeft?.let {
        val distance = bannerDistance(it, metric)
        t("guidance.transit.station.left", mapOf("distance" to "${distance.value} ${t("guidance.units.${distance.unit.id}")}"))
    } ?: view.advancesInMs?.let { t("guidance.transit.station.advancesIn", mapOf("duration" to rideDuration(it / 1000, t))) }
    val meta = listOfNotNull(landmark, t("guidance.transit.station.stepOf", mapOf("n" to (view.index + 1).toString(), "total" to view.total.toString())), pace).joinToString(" · ")
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.primary, contentColor = colors.onPrimary, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LucideIcon(stationStepIcon(step), 28.dp, Modifier.align(Alignment.Top))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                level?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
                Text(text, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 3)
                Muted(meta)
            }
            CardButton(t(if (view.next == null) "guidance.transit.station.done" else "guidance.transit.station.next"), onClick = onNext)
        }
    }
}
