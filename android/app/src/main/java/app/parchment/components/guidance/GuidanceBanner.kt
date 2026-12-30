package app.parchment.components.guidance

import app.parchment.styles.LocalDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.parchment.components.ui.CappedFontScale
import app.parchment.components.directions.ManeuverIcon
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.bannerDistance
import app.parchment.lib.guidance.bannerHeadline
import app.parchment.lib.guidance.bannerRoad
import app.parchment.lib.guidance.instructions.InstructionContext
import app.parchment.lib.guidance.instructions.bannerCue
import app.parchment.lib.guidance.instructions.bannerTitle
import app.parchment.lib.guidance.instructions.richInstruction
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.guidance.lanesAhead
import app.parchment.lib.guidance.maneuverLook
import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus

/** What the banner shows in its place of precedence (`ManeuverBanner`). */
sealed interface BannerContent {
    data object Waiting : BannerContent
    data class Headline(val text: String, val hint: String?) : BannerContent
    data class TurnAround(val then: String, val side: DrivingSide = DrivingSide.Right) : BannerContent
    /** [cue] is rich guidance's landmark line; [lanes] the approach lanes once the turn is close. */
    data class Maneuver(
        val look: ManeuverLook,
        val value: String,
        val unit: String,
        val road: String,
        val then: ManeuverKind?,
        val cue: String? = null,
        val lanes: LanePlan? = null,
    ) : BannerContent {
        val kind: ManeuverKind get() = look.kind
    }
}

fun bannerContent(state: GuidanceState, metric: Boolean, t: Translate): BannerContent {
    if (state.locationOff) return BannerContent.Headline(t("guidance.background.locationOff"), t("guidance.background.locationOffHint"))
    val progress = state.progress ?: return BannerContent.Waiting
    val headline = bannerHeadline(state.status.id, !progress.puck.snapped, t)
    if (headline != null) {
        val hint = when (state.status) {
            GuidanceStatus.Arrived -> state.destinationLabel
            GuidanceStatus.Away -> t("guidance.banner.awayHint")
            GuidanceStatus.Rerouting -> null
            GuidanceStatus.Navigating -> t("guidance.banner.offRouteHint")
        }
        return BannerContent.Headline(headline, hint)
    }
    progress.turnAround?.let { cue ->
        val heading = t("guidance.voice.headings.${cue.heading.id}")
        return BannerContent.TurnAround(
            cue.road?.let { t("guidance.banner.headOn", mapOf("heading" to heading, "road" to it)) } ?: t("guidance.banner.head", mapOf("heading" to heading)),
            state.route?.drivingSide ?: DrivingSide.Right,
        )
    }
    val next = progress.summary.next ?: return BannerContent.Waiting
    val puck = progress.puck
    val distance = bannerDistance(progress.summary.distanceToNext ?: 0.0, metric)
    val rich = state.route?.takeIf { state.richGuidance }?.let { richInstruction(it, next, InstructionContext(puck.s, puck.speed, state.lanePlans[next.index])) }
    return BannerContent.Maneuver(
        look = state.route?.let { maneuverLook(it, next) } ?: ManeuverLook(next.kind, exit = next.instruction.exitNumber),
        value = distance.value,
        unit = t("guidance.units.${distance.unit.id}"),
        road = bannerRoad(next.instruction, next.kind, state.destinationLabel, t, rich?.let { bannerTitle(it, t) }),
        then = progress.summary.then?.kind,
        cue = rich?.let { bannerCue(it, t) },
        lanes = lanesAhead(state.lanePlans, next, progress.summary.distanceToNext, puck.speed),
    )
}

/**
 * The next turn as a floating card at the top, the Google Maps way: a filled primary card with the arrow, the distance
 * large and the road under it, and a "Then" strip for a close following turn. [dash] takes the wide layout's larger,
 * arm's-length sizes.
 */
@Composable
fun GuidanceBanner(content: BannerContent, modifier: Modifier = Modifier, dash: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val t = rememberTranslate()
    val (container, onContainer) = guidanceBannerColors()
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = container, contentColor = onContainer, shadowElevation = 6.dp) {
        CappedFontScale {
        Column {
            when (content) {
                BannerContent.Waiting -> Text(
                    t("guidance.waitingForLocation"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                )
                is BannerContent.Headline -> Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(content.text, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                    content.hint?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = LocalMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    action?.let { Row(Modifier.padding(top = 12.dp)) { it() } }
                }
                is BannerContent.TurnAround -> ManeuverRow(ManeuverLook(ManeuverKind.UTurn, side = content.side), dash) {
                    Text(t("guidance.banner.turnAround"), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                    Text(content.then, style = MaterialTheme.typography.bodyLarge, color = LocalMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                is BannerContent.Maneuver -> {
                    ManeuverRow(content.look, dash) {
                        Text(
                            buildAnnotatedString {
                                append(content.value)
                                withStyle(SpanStyle(fontSize = if (dash) 24.sp else 20.sp, fontWeight = FontWeight.Normal, color = LocalMuted())) { append(" " + content.unit) }
                            },
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, fontSize = if (dash) 52.sp else 40.sp, lineHeight = if (dash) 56.sp else 44.sp, fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        Text(
                            content.road,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = if (dash) 26.sp else 22.sp, lineHeight = if (dash) 32.sp else 28.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        content.cue?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = LocalMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    content.lanes?.let { lanes ->
                        HorizontalDivider(color = onContainer.copy(alpha = 0.16f))
                        LaneStrip(lanes, content.kind, dash = dash)
                    }
                    content.then?.let { then ->
                        HorizontalDivider(color = onContainer.copy(alpha = 0.16f))
                        Row(
                            Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(t("guidance.banner.then"), style = MaterialTheme.typography.bodyLarge, color = LocalMuted())
                            ManeuverIcon(then, Modifier.size(if (dash) 28.dp else 24.dp))
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ManeuverRow(look: ManeuverLook, dash: Boolean, text: @Composable () -> Unit) {
    Row(Modifier.padding(if (dash) 20.dp else 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (dash) 20.dp else 16.dp)) {
        ManeuverIcon(look, Modifier.size(if (dash) 64.dp else 48.dp))
        Column(Modifier.weight(1f)) { text() }
    }
}

@Composable
private fun LocalMuted(): Color = LocalContentColor.current.copy(alpha = 0.78f)

/** Google Maps' banner stays deep at night: the primary role by day, the primary container in dark. */
@Composable
fun guidanceBannerColors(): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return if (LocalDarkTheme.current) colors.primaryContainer to colors.onPrimaryContainer else colors.primary to colors.onPrimary
}

/** The road the traveller is on, as a pill under the puck (`RoadNameLabel`). */
@Composable
fun RoadNamePill(name: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 2.dp) {
        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

/** No usable fix lately: the puck is estimated (`SignalLostChip`). */
@Composable
fun GuidanceNoticeChip(text: String, icon: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, shadowElevation = 2.dp) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LucideIcon(icon, 16.dp)
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 2)
        }
    }
}
