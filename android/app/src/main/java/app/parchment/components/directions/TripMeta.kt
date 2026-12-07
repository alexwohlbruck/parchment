package app.parchment.components.directions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.directions.getTripTypeIcon
import app.parchment.lib.directions.tripType
import app.parchment.lib.directions.typeSegments
import app.parchment.lib.units.formatDistance
import app.parchment.stores.UnitSystem
import app.parchment.types.CurrencyAmount
import app.parchment.types.TripOption
import java.text.NumberFormat
import java.util.Currency

private val PURE_TRANSIT = setOf("transit", "transitWalking")

/** A data colour (mode, line or category CSS hex) as a Compose colour. */
internal fun cssColor(css: String): Color = parseCssColor(css)?.let(::Color) ?: Color.Unspecified

/** The trip's cost in its own currency and the device's locale. */
fun formatCost(cost: CurrencyAmount): String = NumberFormat.getCurrencyInstance().apply {
    runCatching { currency = Currency.getInstance(cost.currency) }
}.format(cost.amount)

/**
 * The web's `TripMeta`: under a trip, its direction ("toward …") or type in semibold after the type icon, then the type
 * when the direction led, the distance with [showDistance], and the cost, dot-separated. [hideType] leaves the type out
 * under a section that already names it.
 */
@Composable
fun TripMeta(trip: TripOption, showDistance: Boolean, hideType: Boolean, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val unitSystem by LocalAppContainer.current.appStore.unitSystem.collectAsStateWithLifecycle()
    val segments = trip.typeSegments()
    val type = tripType(segments)
    val ride = trip.segments.firstOrNull { it.mode == "transit" && (!it.headsign.isNullOrEmpty() || !it.directionLabel.isNullOrEmpty()) }
    val direction = ride?.let { it.directionLabel?.ifEmpty { null } ?: t("directions.toward", mapOf("headsign" to it.headsign.orEmpty())) }
    val typeLabel = if (hideType || (direction != null && type.key in PURE_TRANSIT)) null else t("directions.tripTypes.${type.key}", emptyMap())
    val lead = direction ?: typeLabel
    val details = listOfNotNull(
        typeLabel.takeIf { direction != null },
        formatDistance(trip.totalDistance, unitSystem == UnitSystem.Metric).takeIf { showDistance },
        trip.cost?.let(::formatCost),
    )
    if (lead == null && details.isEmpty()) return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (lead != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LucideIcon(getTripTypeIcon(segments), 12.dp, tint = cssColor(getTravelModeColor(type.iconMode)))
            Text(
                lead,
                fontSize = if (direction != null) 12.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (direction != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        details.forEachIndexed { i, detail ->
            if (lead != null || i > 0) Box(Modifier.size(2.dp).background(muted.copy(alpha = 0.5f), CircleShape))
            Text(detail, fontSize = 11.sp, color = muted, maxLines = 1, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
        }
    }
}
