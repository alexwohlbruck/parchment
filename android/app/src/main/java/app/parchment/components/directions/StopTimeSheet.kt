package app.parchment.components.directions

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.lib.directions.ClockStyle
import app.parchment.lib.directions.DWELL_OPTIONS
import app.parchment.lib.directions.QUICK_OFFSETS
import app.parchment.lib.directions.WaypointRole
import app.parchment.lib.directions.buildConstraint
import app.parchment.lib.directions.constraintWarning
import app.parchment.lib.directions.formatDwell
import app.parchment.lib.directions.draftStart
import app.parchment.lib.directions.roundUpToFive
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** What a stop's time sheet needs (`timeProps`). */
data class StopTimeTarget(
    val index: Int,
    val role: WaypointRole,
    val label: String?,
    val constraint: WaypointTimeConstraint?,
    val previous: WaypointTimeConstraint?,
    val next: WaypointTimeConstraint?,
    val arrivesAt: Instant?,
    val earliest: Instant?,
    val latest: Instant?,
)

/**
 * The web's `WaypointTimePopover` for one stop: leave after or arrive by a day and time, quick offsets, a stay, and the
 * one reason the time can't hold. Nothing applies until Done, since each change re-plans the trip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopTimeSheet(target: StopTimeTarget, onApply: (WaypointTimeConstraint?) -> Unit, onDismiss: () -> Unit) {
    val t = rememberTranslate()
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val use24Hour = DateFormat.is24HourFormat(context)
    val style = ClockStyle(use24Hour, zone)
    val isStop = target.role == WaypointRole.Via
    val baseline = remember { roundUpToFive(target.earliest ?: roundUpToFive(target.arrivesAt ?: Instant.now())) }
    val start = remember { draftStart(target.constraint?.time?.let(Instant::parse), baseline).atZone(zone) }
    var mode by remember {
        mutableStateOf(target.constraint?.mode ?: if (target.role == WaypointRole.Destination) WaypointTimeMode.ArriveBy else WaypointTimeMode.DepartAfter)
    }
    var day by remember { mutableStateOf(start.toLocalDate()) }
    var timed by remember { mutableStateOf(target.constraint == null || target.constraint.time != null) }
    var dwell by remember { mutableStateOf(target.constraint?.dwellTime) }
    var picking by remember { mutableStateOf(false) }
    val clock = rememberTimePickerState(start.hour, start.minute, use24Hour)
    LaunchedEffect(clock) { snapshotFlow { clock.hour to clock.minute }.collect { timed = true } }
    val today = LocalDate.now(zone)
    val floor = target.earliest?.atZone(zone)?.toLocalDate()
    val ceiling = target.latest?.atZone(zone)?.toLocalDate()
    fun outOfRange(date: LocalDate) = (floor != null && date.isBefore(floor)) || (ceiling != null && date.isAfter(ceiling))
    val draft = if (timed) ZonedDateTime.of(day, LocalTime.of(clock.hour, clock.minute), zone).toInstant() else null
    val warning = constraintWarning(draft, dwell, t, target.previous, target.next, style = style)

    fun shiftBy(minutes: Int) {
        var next = (draft ?: baseline).plusSeconds(minutes * 60L)
        if (target.latest != null && next.isAfter(target.latest)) next = target.latest
        val at = next.atZone(zone)
        timed = true
        day = at.toLocalDate()
        clock.hour = at.hour
        clock.minute = at.minute
    }

    val heading = when (target.role) {
        WaypointRole.Origin -> t("directions.waypointTime.leave")
        WaypointRole.Destination -> t("directions.waypointTime.arrive")
        else -> target.label?.trim()?.ifEmpty { null } ?: t("directions.waypointTime.thisStop")
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(heading, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                target.arrivesAt?.let {
                    Text(
                        t("directions.waypointTime.arriving", mapOf("time" to style.clock(it))),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (isStop) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(WaypointTimeMode.DepartAfter to "directions.waypointTime.leaveAfter", WaypointTimeMode.ArriveBy to "directions.waypointTime.arriveBy")
                    .forEachIndexed { index, (value, key) ->
                        SegmentedButton(
                            selected = mode == value,
                            onClick = { mode = value },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                            label = { Text(t(key), maxLines = 1) },
                        )
                    }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(today to "directions.waypointTime.today", today.plusDays(1) to "directions.waypointTime.tomorrow").forEach { (date, key) ->
                    FilterChip(
                        selected = timed && day == date,
                        enabled = !outOfRange(date),
                        onClick = {
                            day = date
                            timed = true
                        },
                        label = { Text(t(key)) },
                    )
                }
                val other = day != today && day != today.plusDays(1)
                FilterChip(
                    selected = timed && other,
                    onClick = { picking = true },
                    label = { Text(if (other) DateTimeFormatter.ofPattern("d MMM").format(day) else t("directions.waypointTime.other")) },
                )
            }
            TimePicker(clock, Modifier.align(Alignment.CenterHorizontally).alpha(if (timed) 1f else 0.38f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isStop) FilterChip(selected = !timed, onClick = { timed = !timed }, label = { Text(t("directions.waypointTime.anyTime")) })
                QUICK_OFFSETS.forEach { minutes -> AssistChip(onClick = { shiftBy(minutes) }, label = { Text("+" + formatDwell(minutes, t)) }) }
            }
            if (isStop) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("directions.waypointTime.stay"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DWELL_OPTIONS.forEach { minutes ->
                        FilterChip(selected = dwell == minutes, onClick = { dwell = if (dwell == minutes) null else minutes }, label = { Text(formatDwell(minutes, t)) })
                    }
                }
            }
            warning?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onApply(null) }) { Text(t("general.remove")) }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onApply(buildConstraint(mode, draft, dwell)) }) { Text(t("general.done")) }
            }
        }
    }

    if (picking) {
        val dates = rememberDatePickerState(
            initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = !outOfRange(Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate())
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    dates.selectedDateMillis?.let {
                        day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        timed = true
                    }
                    picking = false
                }) { Text(t("general.done")) }
            },
        ) { DatePicker(dates) }
    }
}
