package app.parchment.components.directions.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.PreferenceControl
import app.parchment.lib.directions.PreferenceSection
import app.parchment.lib.directions.preferenceControls
import app.parchment.lib.directions.preferenceHintKey
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.stringId
import app.parchment.stores.UnitSystem
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Where the routing controls sit: the planner's sheet, or Settings rows with descriptions. */
enum class PreferenceLayout { Compact, Settings }

/** The web's icons for each routing preference. */
private val PREFERENCE_ICONS = mapOf(
    "routingEngine" to "Waypoints",
    "useKnownVehicleLocations" to "CarFront",
    "useKnownParkingLocations" to "SquareParking",
    "ferries" to "Ship",
    "hills" to "Mountain",
    "litPaths" to "Lightbulb",
    "walkingSpeed" to "Gauge",
    "wheelchairAccessible" to "Accessibility",
    "bicycleType" to "Bike",
    "safetyVsSpeed" to "Shield",
    "surfaceQuality" to "Spline",
    "cyclingSpeed" to "Gauge",
    "maxWalkingDistance" to "Footprints",
    "maxTransfers" to "ArrowRightLeft",
    "transitBufferMinutes" to "Timer",
    "highways" to "Route",
    "tolls" to "CircleDollarSign",
    "preferHOV" to "Users",
)

private const val WEIGHT_STEP = 0.01

/** The section of [modeKey]'s own fields. */
fun modeSection(modeKey: String): PreferenceSection =
    PreferenceSection.entries.first { it != PreferenceSection.General && it.modeKey == modeKey }

/**
 * One row per routing control [section] shows for the selected engine, written through to the store at once.
 * Sliders keep their drag locally and write when released, so a drag plans once.
 */
@Composable
fun routingRows(section: PreferenceSection, layout: PreferenceLayout): List<SettingsRow> {
    val container = LocalAppContainer.current
    val store = container.navigationPreferencesStore
    val routing by store.routing.collectAsStateWithLifecycle()
    val engines by container.routingEnginesStore.engines.collectAsStateWithLifecycle()
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = units == UnitSystem.Metric
    val t = rememberTranslate()
    val controls = preferenceControls(section, routing.merged(section.modeKey), engines, metric, settings = layout == PreferenceLayout.Settings)
    val write = { key: String, value: JsonElement -> store.setRouting(section.modeKey, key, value) }
    return controls.map { control -> key(control.key) { controlRow(control, t, metric, write) } }
}

@Composable
private fun controlRow(control: PreferenceControl, t: Translate, metric: Boolean, write: (String, JsonElement) -> Unit): SettingsRow {
    val leading = @Composable { PreferenceIcon(control.key) }
    return when (control) {
        is PreferenceControl.Slider -> sliderRow(
            t(control.label), leading, null, control.value, 0.0..1.0, WEIGHT_STEP,
            hint = { hintText(preferenceHintKey(control.key, it)) },
            endLabels = control.endLabels?.let { (start, end) -> t(start) to t(end) },
        ) { write(control.key, JsonPrimitive(it)) }
        is PreferenceControl.WeightSwitch -> switchRow(t(control.label), leading, control.checked) {
            write(control.key, JsonPrimitive(control.weight.flag(it)))
        }
        is PreferenceControl.Toggle -> switchRow(t(control.label), leading, control.checked, control.description?.let { t(it) }) {
            write(control.key, JsonPrimitive(it))
        }
        is PreferenceControl.Value -> sliderRow(
            t(control.label), leading, null, control.shown, control.range, control.unit.step,
            hint = { control.unit.hint(it, metric) },
        ) { write(control.key, JsonPrimitive(control.unit.stored(it, metric))) }
        is PreferenceControl.Buffer -> sliderRow(
            t(control.label), leading, t(control.description), control.value.toDouble(),
            control.range.first.toDouble()..control.range.last.toDouble(), 1.0,
            hint = { bufferHint(t, it.roundToInt()) },
        ) { write(control.key, JsonPrimitive(it.roundToInt())) }
        is PreferenceControl.Menu -> menuRow(
            t(control.label), leading,
            options = control.options.map { it.id to if (it.translated) t(it.label) else it.label },
            selected = control.selected.orEmpty(),
            onSelect = { write(control.key, JsonPrimitive(it)) },
        )
        is PreferenceControl.Stepper -> SettingsRow(
            headline = t(control.label),
            leading = leading,
            trailing = { Stepper(control.value, control.range) { write(control.key, JsonPrimitive(it)) } },
        )
    }
}

@Composable
private fun PreferenceIcon(key: String) = LucideIcon(PREFERENCE_ICONS[key] ?: "SlidersHorizontal", 20.dp)

/** The hint's wording, or nothing where the web has none for this key. */
@Composable
private fun hintText(key: String): String = LocalResources.current.let { resources -> resources.stringId(key)?.let(resources::getString).orEmpty() }

private fun bufferHint(t: Translate, minutes: Int): String =
    if (minutes == 0) t("directions.preferences.fields.cutItFine")
    else t.translate("directions.preferences.fields.minutes", mapOf("count" to "$minutes"), minutes)

/** A row whose value is a slider under it, with [hint] as the reading at the end of the row. */
@Composable
fun sliderRow(
    headline: String,
    leading: @Composable () -> Unit,
    supporting: String?,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    hint: @Composable (Double) -> String,
    endLabels: Pair<String, String>? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    onCommit: (Double) -> Unit,
): SettingsRow {
    var dragged by remember(value) { mutableStateOf<Double?>(null) }
    val shown = dragged ?: value
    return SettingsRow(
        headline = headline,
        supporting = supporting,
        leading = leading,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint(shown), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                trailingAction?.invoke()
            }
        },
        below = {
            Column {
                Slider(
                    value = shown.toFloat(),
                    onValueChange = { dragged = snap(it.toDouble(), range, step) },
                    onValueChangeFinished = { dragged?.let(onCommit) },
                    valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
                )
                endLabels?.let { (start, end) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(start, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Text(end, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
    )
}

private fun snap(value: Double, range: ClosedFloatingPointRange<Double>, step: Double): Double {
    val stepped = range.start + Math.round((value - range.start) / step) * step
    return (Math.round(stepped * 1000) / 1000.0).coerceIn(range.start, range.endInclusive)
}

@Composable
private fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedIconButton(onClick = { onChange(value - 1) }, enabled = value > range.first, modifier = Modifier.size(STEPPER_BUTTON)) {
            LucideIcon("Minus", 16.dp)
        }
        Text(
            "$value",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 28.dp),
        )
        OutlinedIconButton(onClick = { onChange(value + 1) }, enabled = value < range.last, modifier = Modifier.size(STEPPER_BUTTON)) {
            LucideIcon("Plus", 16.dp)
        }
    }
}

private val STEPPER_BUTTON = 32.dp
