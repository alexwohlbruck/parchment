package app.parchment.components.directions

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.lib.directions.TravelTime
import app.parchment.lib.time.DurationUnit
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.time.formatDurationParts

internal val DURATION_UNIT_KEYS = mapOf(
    DurationUnit.Minutes to "directions.duration.minutes",
    DurationUnit.Hours to "directions.duration.hours",
    DurationUnit.HourMinutes to "directions.duration.hourMinutes",
)

/** A duration as its value then a smaller unit, "25 min" or "1 h 5 m" (`formatDurationParts`). */
@Composable
fun DurationLabel(seconds: Double, style: TextStyle, unitSize: TextUnit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val text = buildAnnotatedString {
        formatDurationParts(seconds).forEachIndexed { i, part ->
            if (i > 0) append(" ")
            append(part.value.toString())
            withStyle(SpanStyle(fontSize = unitSize)) { append(" " + t(DURATION_UNIT_KEYS.getValue(part.unit), emptyMap())) }
        }
    }
    Text(text, style = style.copy(fontFeatureSettings = "tnum"), maxLines = 1, modifier = modifier)
}

/** "1 hr 5 min", for the place's Directions button. */
@Composable
fun longDuration(seconds: Double): String {
    val t = rememberTranslate()
    return formatDurationLong(seconds, t("directions.duration.hoursLong", emptyMap()), t("directions.duration.minutes", emptyMap()))
}

/** A mode button's time: the time when ready, a pulsing pill while loading, nothing otherwise. */
@Composable
fun TravelTimeLabel(time: TravelTime, modifier: Modifier = Modifier) {
    when (time) {
        is TravelTime.Ready -> DurationLabel(
            time.seconds,
            MaterialTheme.typography.labelSmall,
            MaterialTheme.typography.labelSmall.fontSize * 0.85f,
            modifier,
        )
        TravelTime.Loading -> {
            val pulse by rememberInfiniteTransition(label = "travel-time").animateFloat(
                initialValue = 0.25f,
                targetValue = 0.6f,
                animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
                label = "pulse",
            )
            Box(modifier.size(24.dp, 6.dp).alpha(pulse).background(LocalContentColor.current, CircleShape))
        }
        TravelTime.None, TravelTime.Unknown -> Unit
    }
}
