package app.parchment.components.map.layers

import app.parchment.components.ui.groupedContainer
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.intl.Locale as ComposeLocale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.R
import app.parchment.lib.maptime.minutesOfDay
import app.parchment.lib.maptime.weekdayIndex
import app.parchment.stores.MapTimeStore
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private const val STEP_MINUTES = 5
private const val MAX_MINUTES = 24 * 60 - STEP_MINUTES

/** The time every active temporal layer draws: the shown time with Now, a Monday-first day strip, and the time of day. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MapTimeControl(store: MapTimeStore) {
    val time by store.time.collectAsStateWithLifecycle()
    val live by store.isLive.collectAsStateWithLifecycle()
    val locale = ComposeLocale.current.platformLocale
    val formatter = remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEjmm"), locale) }
    val day = weekdayIndex(time)
    val minutes = minutesOfDay(time)

    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.groupedContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatter.format(time),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = live,
                    onClick = store::goLive,
                    label = { Text(stringResource(R.string.layers__time__now)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_sensors), contentDescription = null, Modifier.size(18.dp)) },
                )
            }
            DayStrip(day, locale) { store.setFixedTime(it, minutes) }
            val label = stringResource(R.string.layers__time__title)
            Slider(
                value = minutes.toFloat(),
                onValueChange = { store.setFixedTime(day, ((it / STEP_MINUTES).roundToInt() * STEP_MINUTES).coerceIn(0, MAX_MINUTES)) },
                valueRange = 0f..MAX_MINUTES.toFloat(),
                steps = MAX_MINUTES / STEP_MINUTES - 1,
                colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

/** Seven narrow weekday letters, Monday first, as a connected single-select button group. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DayStrip(selected: Int, locale: Locale, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        for (index in 0 until 7) {
            val day = DayOfWeek.of(index + 1)
            val name = day.getDisplayName(TextStyle.FULL, locale)
            ToggleButton(
                checked = index == selected,
                onCheckedChange = { onSelect(index) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    6 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .semantics {
                        role = Role.RadioButton
                        contentDescription = name
                    },
            ) {
                Text(day.getDisplayName(TextStyle.NARROW, locale))
            }
        }
    }
}
