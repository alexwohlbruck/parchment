package app.parchment.components.transit.departures

import app.parchment.components.ui.t
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.place.header.forest600
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.StationRouteBullet
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.transit.BoardDeparture
import app.parchment.lib.transit.DELAY_NOTICE_SEC
import app.parchment.lib.transit.delayPhrase
import app.parchment.lib.transit.isSoon
import app.parchment.types.Coordinates
import app.parchment.types.TransitRoute
import java.time.Instant

/** Green, the palette's open colour, as the header marks a place open and Google Maps a live time. */
internal val LiveGreen: Color get() = forest600

/**
 * One route and direction as Google Maps lists a station's departures: the line's bullet, the headsign with the
 * line's name under it, and the next run large with the following ones small. A live run is green with the pulsing
 * [RealtimeMark]; a run leaving within the minute is green too. 48 dp tall at least. Under a route's own heading
 * ([showRoute] false) the row is the headsign and times alone. [onClick] opens the line following the next run.
 */
@Composable
fun DepartureRow(
    route: TransitRoute,
    headsign: String,
    departures: List<BoardDeparture>,
    at: Coordinates?,
    now: Instant,
    format: BoardFormat,
    modifier: Modifier = Modifier,
    laterCount: Int = 2,
    showRoute: Boolean = true,
    onClick: (() -> Unit)? = null,
    /** Long press offers to count the next run down on the lock screen. */
    onCountdown: (() -> Unit)? = null,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val first = departures.firstOrNull()
    val lineName = route.longName?.ifEmpty { null } ?: route.shortName
    var menu by remember { mutableStateOf(false) }
    val countdown = onCountdown?.takeIf { first != null }
    Box {
        Row(
            modifier
                .fillMaxWidth()
                .then(
                    when {
                        countdown != null -> Modifier.combinedClickable(role = Role.Button, onClick = { onClick?.invoke() }, onLongClick = { menu = true })
                        onClick != null -> Modifier.clickable(role = Role.Button, onClick = onClick)
                        else -> Modifier
                    },
                )
                .heightIn(min = 48.dp)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showRoute) Box(Modifier.widthIn(min = BULLET_SLOT), contentAlignment = Alignment.CenterStart) { StationRouteBullet(route, at, size = BulletSize.Md) }
            Column(Modifier.weight(1f)) {
                Text(headsign, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                lineName?.takeIf { showRoute && it != headsign }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (first != null) {
                Column(horizontalAlignment = Alignment.End) {
                    val live = first.departure.realTime == true
                    val green = live || isSoon(first, now)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (live) RealtimeMark()
                        TickingText(format.countdown(first, now), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium), if (green) LiveGreen else Color.Unspecified)
                    }
                    first.departure.takeIf { live }?.delay?.let { delay -> DelayText(delay) }
                    val later = departures.drop(1).take(laterCount)
                    if (later.isNotEmpty()) {
                        Text(
                            later.joinToString(", ") { format.countdown(it, now) },
                            style = MaterialTheme.typography.bodySmall,
                            color = muted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (countdown != null) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(t("platform.departure.track")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
                    onClick = {
                        menu = false
                        countdown()
                    },
                )
            }
        }
    }
}

/** A time that slides up to its next value, as a departure board's digits turn over. Still with Reduce Motion. */
@Composable
internal fun TickingText(text: String, style: TextStyle, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    if (rememberReduceMotion()) {
        Text(text, style = style, color = color, maxLines = 1, modifier = modifier)
        return
    }
    AnimatedContent(
        text,
        modifier,
        transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
        label = "time",
    ) { Text(it, style = style, color = color, maxLines = 1) }
}

/** "This time is a live prediction": the broadcast mark, pulsing gently unless motion is reduced. */
@Composable
fun RealtimeMark(modifier: Modifier = Modifier) {
    val reduced = rememberReduceMotion()
    val pulse = if (reduced) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "live")
        val value by transition.animateFloat(1f, 0.45f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "pulse")
        value
    }
    Icon(painterResource(R.drawable.ic_sensors), contentDescription = null, tint = LiveGreen, modifier = modifier.size(14.dp).alpha(pulse))
}

/** "4 min late" in the error colour, "2 min early" in the tertiary, when the run is a minute or more off. */
@Composable
fun DelayText(delaySec: Int) {
    val t = app.parchment.lib.i18n.rememberTranslate()
    val phrase = delayPhrase(delaySec, t) ?: return
    Text(
        phrase,
        style = MaterialTheme.typography.labelSmall,
        color = if (delaySec >= DELAY_NOTICE_SEC) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
    )
}

/** Wide enough for a word pill at `md`, so the headsigns beside a circle and a pill line up. */
internal val BULLET_SLOT = 48.dp
