package app.parchment.components.offline

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import app.parchment.R
import app.parchment.components.ui.t
import app.parchment.lib.offline.KeepUntil
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The short month and day a keep, timetable or update date shows as. */
object KeepUntilLabel {
    private val formatter get() = DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd"))

    fun short(day: String): String = KeepUntil.date(day)?.let(::short) ?: day

    fun short(date: LocalDate): String = date.format(formatter)

    @Composable
    fun value(keepUntil: String?): String =
        keepUntil?.let { t("offlineMaps.keep.until", mapOf("date" to short(it))) } ?: t("offlineMaps.keep.forever")
}

/** `KeepUntilPicker.vue` as menu items: the presets with their dates, the current one checked, and Pick a date. */
@Composable
fun KeepUntilMenuItems(selection: String?, choose: (String?) -> Unit, pickDate: () -> Unit) {
    @Composable
    fun option(title: String, day: String?) = DropdownMenuItem(
        text = { Text(title) },
        trailingIcon = day?.let { { Text(KeepUntilLabel.short(it)) } },
        leadingIcon = { if (selection == day) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
        onClick = { choose(day) },
    )
    option(t("offlineMaps.keep.forever"), null)
    KeepUntil.Preset.entries.forEach { preset -> option(t(preset.key), preset.day()) }
    DropdownMenuItem(
        text = { Text(t("offlineMaps.keep.pick")) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_event_upcoming), contentDescription = null) },
        onClick = pickDate,
    )
}

/** Pick a date: a calendar from tomorrow on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeepUntilDatePicker(initial: String?, choose: (String) -> Unit, dismiss: () -> Unit) {
    val tomorrow = KeepUntil.today().plusDays(1)
    val start = maxOf(initial?.let(KeepUntil::date) ?: tomorrow, tomorrow)
    val state = rememberDatePickerState(
        initialSelectedDateMillis = start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isBefore(tomorrow)
            override fun isSelectableYear(year: Int) = year >= tomorrow.year
        },
    )
    DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let { choose(KeepUntil.localDay(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())) }
                    dismiss()
                },
            ) { Text(t("general.save")) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(t("general.cancel")) } },
    ) { DatePicker(state) }
}
