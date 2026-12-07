package app.parchment.components.directions

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.AdviceStatus
import app.parchment.lib.directions.TripChip
import app.parchment.lib.directions.chipSegments
import app.parchment.lib.directions.formatTimeRange
import app.parchment.lib.directions.getModeIcon
import app.parchment.lib.directions.getSegmentIcon
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.directions.routeHex
import app.parchment.lib.directions.tripChips
import app.parchment.types.TripOption

/** The web's `TripListRow`: the duration and the time range, the leg chips, the row text with the distance, then the advice. */
@Composable
fun TripListRow(trip: TripOption, hideType: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier, advice: AdviceStatus? = null) {
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    Column(
        modifier.fillMaxWidth().tripContainer(trip.id).clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DurationLabel(trip.totalDuration, TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface), 12.sp)
            Spacer(Modifier.weight(1f))
            Text(
                formatTimeRange(trip.startTime, trip.endTime, use24Hour),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TripLegChips(trip)
        TripMeta(trip, showDistance = true, hideType = hideType)
        advice?.let { AdviceStatusLine(it) }
    }
}

/** The web's `TripLegChips`: walks with minutes, transit lines on their coloured badge, other vehicles with minutes, chevron-separated. */
@Composable
fun TripLegChips(trip: TripOption, modifier: Modifier = Modifier) {
    val chips = tripChips(trip.chipSegments())
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        chips.forEachIndexed { i, chip ->
            if (i > 0) LucideIcon("ChevronRight", 12.dp, tint = muted.copy(alpha = 0.6f))
            when (chip) {
                is TripChip.Walk -> ModeMinutes(getModeIcon("walking"), "walking", chip.minutes)
                is TripChip.Vehicle -> ModeMinutes(getModeIcon(chip.mode), chip.mode, chip.minutes)
                is TripChip.Transit -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    LucideIcon(getSegmentIcon("transit", chip.routeType), 14.dp, tint = muted)
                    chip.label?.let { label ->
                        val background = chip.color?.let { cssColor(routeHex(it)) } ?: cssColor(getTravelModeColor("transit"))
                        Box(Modifier.widthIn(max = 160.dp).background(background, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                            Text(
                                label,
                                color = chip.textColor?.let { cssColor(routeHex(it)) } ?: cssColor("#ffffff"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeMinutes(icon: String, mode: String, minutes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        LucideIcon(icon, 14.dp, tint = cssColor(getTravelModeColor(mode)))
        Text(minutes.toString(), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
