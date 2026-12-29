package app.parchment.components.guidance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.HazardAhead
import app.parchment.lib.guidance.SpeedDisplay
import app.parchment.lib.guidance.Speeding
import app.parchment.lib.guidance.bannerDistance
import app.parchment.lib.guidance.displaySpeed
import app.parchment.lib.guidance.modeProfile
import app.parchment.lib.guidance.postedLimit
import app.parchment.lib.guidance.showsLimit
import app.parchment.lib.guidance.showsSpeedometer
import app.parchment.lib.guidance.speeding
import app.parchment.lib.i18n.rememberTranslate

// Road signs are drawn in their real-world colours, not the theme's.
private val SIGN_FACE = Color.White
private val SIGN_INK = Color(0xFF18181B)
private val SIGN_RING = Color(0xFFDC2626)

/**
 * The web's `SpeedPanel`: the posted limit as the region's sign (a LIMIT rectangle for mph, a red ring for km/h) over
 * the speedometer, which warns over the limit. Driving shows both, cycling the speedometer only, walking nothing.
 */
@Composable
fun SpeedPanel(speedMps: Double?, limitKmh: Double?, travelMode: String, display: SpeedDisplay, metric: Boolean, modifier: Modifier = Modifier, dash: Boolean = false, car: Boolean = false) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val profile = modeProfile(travelMode)
    val current = speedMps?.takeIf { it.isFinite() && it >= 0 }?.let { displaySpeed(it, metric) }
    val limit = limitKmh?.takeIf { profile.speedLimit && display.showsLimit }?.let { postedLimit(it, metric) }
    val speedometer = profile.speedometer && display.showsSpeedometer && current != null
    if (limit == null && !speedometer) return
    val level = current?.let { speeding(it.toDouble(), limit?.toDouble()) } ?: Speeding.Under

    if (car) {
        // Keep both numbers in a single short row below the road, with the
        // regulatory sign distinct from the live reading in day and night.
        Surface(modifier, shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh, shadowElevation = 4.dp) {
            Row(Modifier.padding(5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (limit != null) {
                    val shape = if (metric) CircleShape else RoundedCornerShape(6.dp)
                    Column(Modifier.width(54.dp).height(54.dp).background(SIGN_FACE, shape)
                        .border(if (metric) 4.dp else 2.dp, if (metric) SIGN_RING else SIGN_INK, shape),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (!metric) Text(t("guidance.speed.limitSign"), fontSize = 10.sp, lineHeight = 12.sp,
                            fontWeight = FontWeight.Bold, color = SIGN_INK, maxLines = 1)
                        Text("$limit", fontSize = if (limit >= 100) 21.sp else 26.sp, lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold, color = SIGN_INK, maxLines = 1)
                    }
                }
                if (speedometer) {
                    val (bg, fg) = when (level) {
                        Speeding.FarOver -> colors.error to colors.onError
                        Speeding.Over -> colors.errorContainer to colors.onErrorContainer
                        Speeding.Under -> Color.Transparent to colors.onSurface
                    }
                    Column(Modifier.width(58.dp).height(54.dp).background(bg, RoundedCornerShape(12.dp)),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("$current", color = fg, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 27.sp, maxLines = 1)
                        Text(t(if (metric) "guidance.units.kmh" else "guidance.units.mph"), color = fg, fontSize = 11.sp, lineHeight = 13.sp)
                    }
                }
            }
        }
        return
    }

    Surface(modifier.width(if (dash) 80.dp else 64.dp), shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh, shadowElevation = 4.dp) {
        Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (limit != null && !metric) {
                Column(
                    Modifier.fillMaxWidth().height(if (dash) 76.dp else 60.dp).background(SIGN_FACE, RoundedCornerShape(14.dp)).border(BorderStroke(2.dp, SIGN_INK), RoundedCornerShape(14.dp)),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(t("guidance.speed.limitSign"), fontSize = if (dash) 11.sp else 9.sp, fontWeight = FontWeight.Bold, color = SIGN_INK)
                    Text("$limit", fontSize = if (dash) 32.sp else 26.sp, fontWeight = FontWeight.Bold, color = SIGN_INK, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"))
                }
            } else if (limit != null) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).background(SIGN_FACE, CircleShape).border(5.dp, SIGN_RING, CircleShape), contentAlignment = Alignment.Center) {
                    Text("$limit", fontSize = if (dash) 28.sp else 22.sp, fontWeight = FontWeight.Bold, color = SIGN_INK, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"))
                }
            }
            if (speedometer) {
                val (container, content) = when (level) {
                    Speeding.FarOver -> colors.error to colors.onError
                    Speeding.Over -> colors.errorContainer to colors.onErrorContainer
                    Speeding.Under -> Color.Transparent to colors.onSurface
                }
                Surface(Modifier.fillMaxWidth().height(if (dash) 72.dp else 56.dp), shape = RoundedCornerShape(14.dp), color = container, contentColor = content) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$current", fontSize = if (dash) 32.sp else 26.sp, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"))
                        Text(t(if (metric) "guidance.units.kmh" else "guidance.units.mph"), fontSize = if (dash) 11.sp else 10.sp, color = if (level == Speeding.Under) colors.onSurfaceVariant else content)
                    }
                }
            }
        }
    }
}

/** The next hazard on the route and how far it is (`HazardChip`); a severe one is filled to stand out. */
@Composable
fun HazardChip(ahead: HazardAhead, metric: Boolean, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val severe = ahead.hazard.severity == "high"
    val distance = bannerDistance(ahead.distance, metric)
    Surface(
        modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = if (severe) colors.tertiary else colors.surfaceContainerHigh,
        contentColor = if (severe) colors.onTertiary else colors.onSurface,
        shadowElevation = 2.dp,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LucideIcon("TriangleAlert", 16.dp)
            Text(t("guidance.hazards.${ahead.hazard.kind}"), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
            Text(
                "${distance.value} ${t("guidance.units.${distance.unit.id}")}",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = (if (severe) colors.onTertiary else colors.onSurface).copy(alpha = 0.7f),
            )
        }
    }
}
