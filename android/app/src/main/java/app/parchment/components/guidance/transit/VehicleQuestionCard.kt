package app.parchment.components.guidance.transit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.lib.directions.formatClock
import app.parchment.lib.guidance.VehicleCandidate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.lib.transit.routeTypeValue
import app.parchment.stores.guidance.VehicleQuestion
import java.time.Instant

/** The web's `VehicleQuestion`: which of the likely runs the rider is on, or none of these. */
@Composable
fun VehicleQuestionCard(question: VehicleQuestion, use24Hour: Boolean, onAnswer: (VehicleCandidate?) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
        Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
            Text(
                t("guidance.transit.whichVehicle.${getRouteTypeKey(routeTypeValue(question.routeType))}"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            question.options.forEach { (candidate) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onAnswer(candidate) }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RouteBullet(candidate.line, candidate.color, candidate.textColor, size = BulletSize.Md)
                    Text(
                        formatClock(Instant.ofEpochMilli(candidate.departureMs.toLong()), use24Hour),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                    )
                    Text(
                        candidate.headsign.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            TextButton(onClick = { onAnswer(null) }, modifier = Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp)) { Text(t("guidance.transit.noneOfThese")) }
        }
    }
}
