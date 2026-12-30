package app.parchment.lib.directions

import app.parchment.lib.preferences.DEFAULT_TRANSIT_BUFFER_MINUTES
import app.parchment.lib.preferences.DEFAULT_WALKING_SPEED_KPH
import app.parchment.types.SelectedMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.min
import kotlin.math.roundToInt

// What useRoutingPreferenceControls, PreferenceRow.vue, PreferenceValueSlider and RoutingGeneralFields / RoutingModeFields
// decide: which control each routing preference gets from the engine, its value, hint and unit conversions.

/** `full` is the server's third level: supported, but not as a weight. */
enum class PreferenceSupport { Range, Flag, Unsupported }

/** A routing integration with an active `routing` capability; null [supportedPreferences] supports every key as a weight. */
data class RoutingEngine(val integrationId: String, val name: String, val supportedPreferences: Map<String, PreferenceSupport>? = null) {
    fun support(key: String): PreferenceSupport = supportedPreferences?.let { it[key] ?: PreferenceSupport.Unsupported } ?: PreferenceSupport.Range

    companion object {
        /** A `metadata.supportedPreferences` value: "range", "boolean" / "full", or false. */
        fun parseSupport(value: JsonElement?): PreferenceSupport = when ((value as? JsonPrimitive)?.takeIf { it.isString }?.content) {
            "range" -> PreferenceSupport.Range
            "boolean", "full" -> PreferenceSupport.Flag
            else -> PreferenceSupport.Unsupported
        }

        fun parseSupportedPreferences(metadata: JsonObject?): Map<String, PreferenceSupport>? =
            (metadata?.get("supportedPreferences") as? JsonObject)?.mapValues { parseSupport(it.value) }

        /** The integrations from `GET /integrations/configured` with an active `routing` capability. */
        fun fromIntegrations(integrations: JsonArray): List<RoutingEngine> = integrations.mapNotNull { element ->
            val integration = element as? JsonObject ?: return@mapNotNull null
            val id = integration.string("integrationId") ?: return@mapNotNull null
            val routing = (integration["capabilities"] as? JsonArray)?.firstOrNull { capability ->
                capability is JsonObject && capability.string("id") == "routing" && capability.bool("active") == true
            } as? JsonObject ?: return@mapNotNull null
            RoutingEngine(id, integration.string("name") ?: id, parseSupportedPreferences(routing["metadata"] as? JsonObject))
        }
    }
}

/** The engine the rider picked, else the first. */
fun selectedEngine(engines: List<RoutingEngine>, stored: String?): RoutingEngine? =
    engines.firstOrNull { it.integrationId == stored } ?: engines.firstOrNull()

/** `directions.preferences.hints.<key>.<0–4>`; the UI shows nothing where the key has no wording. */
fun preferenceHintKey(key: String, value: Double): String =
    "directions.preferences.hints.$key.${min(Math.round(value * 4).toInt(), 4)}"

/** The custom model's error as an i18n key, or null when it is empty or a JSON object. */
fun customModelErrorKey(text: String): String? {
    if (text.isBlank()) return null
    val parsed = runCatching { Json.parseToJsonElement(text) }.getOrNull() ?: return "directions.preferences.customModelInvalid"
    return if (parsed is JsonObject) null else "directions.preferences.customModelObject"
}

fun fieldLabel(name: String) = "directions.preferences.fields.$name"

/** A 0–1 weight that becomes a directional switch where the engine only takes a flag (`PreferenceRow`). */
data class WeightPreference(
    val key: String,
    val label: String,
    /** Without one the weight has no switch form. */
    val toggleLabel: String? = null,
    val on: Double = 1.0,
    val off: Double = 0.0,
    /** Avoid-style switches read as on below the midpoint. */
    val onBelow: Boolean = false,
    val fallback: Double = 0.5,
    val endLabels: Pair<String, String>? = null,
) {
    fun isChecked(value: Double?): Boolean = (value ?: fallback).let { if (onBelow) it < 0.5 else it > 0.5 }

    fun isChecked(preferences: JsonObject): Boolean = isChecked(preferences.number(key))

    fun flag(checked: Boolean): Double = if (checked) on else off

    fun control(support: PreferenceSupport): PreferenceSupport = when (support) {
        PreferenceSupport.Flag -> if (toggleLabel == null) PreferenceSupport.Unsupported else PreferenceSupport.Flag
        else -> support
    }
}

private const val KPH_TO_MPH = 0.621371
private const val METERS_PER_MILE = 1609.344

private fun round1(value: Double) = Math.round(value * 10) / 10.0

/** A preference in real units, shown in the rider's units and stored in km/h or metres (`PreferenceValueSlider`). */
enum class ValueUnit(val supportKey: String, val key: String, val label: String) {
    WalkingSpeed("walkingSpeed", "walkingSpeed", "walkingSpeed"),
    CyclingSpeed("cyclingSpeed", "cyclingSpeed", "cyclingSpeed"),
    MaxWalking("maxWalkDistance", "maxWalkingDistance", "maxWalking");

    val default: Double get() = when (this) {
        WalkingSpeed -> DEFAULT_WALKING_SPEED_KPH
        CyclingSpeed -> 18.0
        MaxWalking -> 1000.0
    }

    fun range(metric: Boolean): ClosedFloatingPointRange<Double> = when (this) {
        WalkingSpeed -> 0.5..(if (metric) 10.0 else 6.0)
        CyclingSpeed -> (if (metric) 10.0 else 5.0)..(if (metric) 35.0 else 22.0)
        MaxWalking -> 0.1..(if (metric) 10.0 else 6.2)
    }

    val step: Double get() = when (this) {
        WalkingSpeed -> 0.5
        CyclingSpeed -> 1.0
        MaxWalking -> 0.1
    }

    fun unit(metric: Boolean): String = when (this) {
        MaxWalking -> if (metric) "km" else "mi"
        else -> if (metric) "kph" else "mph"
    }

    fun shown(stored: Double, metric: Boolean): Double = when (this) {
        WalkingSpeed -> if (metric) stored else round1(stored * KPH_TO_MPH)
        CyclingSpeed -> if (metric) stored else Math.round(stored * KPH_TO_MPH).toDouble()
        MaxWalking -> if (metric) Math.round(stored / 100) / 10.0 else round1(stored / METERS_PER_MILE)
    }

    fun stored(shown: Double, metric: Boolean): Double = when (this) {
        WalkingSpeed -> if (metric) shown else round1(shown / KPH_TO_MPH)
        CyclingSpeed -> if (metric) shown else Math.round(shown / KPH_TO_MPH).toDouble()
        MaxWalking -> Math.round(if (metric) shown * 1000 else shown * METERS_PER_MILE).toDouble()
    }

    /** "18 kph", "3.2 mph". */
    fun hint(shown: Double, metric: Boolean) = "${jsNumber(shown)} ${unit(metric)}"
}

/** One row of a preferences section, as it shows given the engine and the current values. Labels are i18n keys. */
sealed interface PreferenceControl {
    val key: String

    data class Slider(override val key: String, val label: String, val value: Double, val hintKey: String, val endLabels: Pair<String, String>?) : PreferenceControl

    /** A weight as a switch: write [weight].flag(checked). */
    data class WeightSwitch(override val key: String, val label: String, val checked: Boolean, val weight: WeightPreference) : PreferenceControl

    data class Toggle(override val key: String, val label: String, val checked: Boolean, val description: String? = null) : PreferenceControl

    /** Write [unit].stored(shown, metric). */
    data class Value(override val key: String, val label: String, val shown: Double, val unit: ValueUnit, val range: ClosedFloatingPointRange<Double>, val hint: String) : PreferenceControl

    data class Menu(override val key: String, val label: String, val options: List<MenuOption>, val selected: String?) : PreferenceControl

    data class Stepper(override val key: String, val label: String, val value: Int, val range: IntRange) : PreferenceControl

    /** Minutes early for transit: hint `cutItFine` at 0, else `minutes` with a count. */
    data class Buffer(override val key: String, val label: String, val description: String, val value: Int, val range: IntRange) : PreferenceControl {
        val hintKey get() = fieldLabel(if (value == 0) "cutItFine" else "minutes")
    }
}

/** [label] is an i18n key, or the engine's own name when [translated] is false. */
data class MenuOption(val id: String, val label: String, val translated: Boolean = true)

enum class PreferenceSection(val modeKey: String) {
    General(SelectedMode.WALKING),
    Walking(SelectedMode.WALKING),
    Cycling(SelectedMode.BIKING),
    Transit(SelectedMode.TRANSIT),
    Driving(SelectedMode.DRIVING),
}

object RoutingWeights {
    val hills = WeightPreference("hills", "hills", "avoidHills", on = 0.0, off = 0.5, onBelow = true)
    val litPaths = WeightPreference("litPaths", "litPaths", "preferLitPaths", on = 1.0, off = 0.0, fallback = 0.0)
    val safetyVsSpeed = WeightPreference("safetyVsSpeed", "safetyVsSpeed", endLabels = "safest" to "fastest")
    val surfaceQuality = WeightPreference("surfaceQuality", "surfaceQuality", "preferPaved", on = 1.0, off = 0.25, fallback = 0.25)
    val highways = WeightPreference("highways", "highways", "avoidHighways", on = 0.0, off = 0.5, onBelow = true)
    val tolls = WeightPreference("tolls", "tolls", "avoidTolls", on = 0.0, off = 0.5, onBelow = true)
    val ferries = WeightPreference("ferries", "ferries", on = 0.0, off = 0.5, onBelow = true)
}

val BICYCLE_TYPES = listOf("Road", "City", "Mountain")

/**
 * The controls a section shows. [preferences] is general merged with the section's mode slice; [settings] adds the
 * descriptions Settings shows and the planner leaves out.
 */
fun preferenceControls(
    section: PreferenceSection,
    preferences: JsonObject,
    engines: List<RoutingEngine>,
    metric: Boolean,
    settings: Boolean = false,
): List<PreferenceControl> {
    val engine = selectedEngine(engines, preferences.string("routingEngine"))
    val support = { key: String -> engine?.support(key) ?: PreferenceSupport.Range }
    val supported = { key: String -> support(key) != PreferenceSupport.Unsupported }

    fun weight(w: WeightPreference): PreferenceControl? {
        val value = preferences.number(w.key)
        return when (w.control(support(w.key))) {
            PreferenceSupport.Range -> (value ?: w.fallback).let {
                PreferenceControl.Slider(w.key, fieldLabel(w.label), it, preferenceHintKey(w.key, it), w.endLabels?.let { (a, b) -> fieldLabel(a) to fieldLabel(b) })
            }
            PreferenceSupport.Flag -> PreferenceControl.WeightSwitch(w.key, fieldLabel(w.toggleLabel!!), w.isChecked(value), w)
            PreferenceSupport.Unsupported -> null
        }
    }

    fun toggle(key: String, label: String) =
        if (supported(key)) PreferenceControl.Toggle(key, fieldLabel(label), preferences.bool(key) ?: false) else null

    fun value(unit: ValueUnit): PreferenceControl? {
        if (!supported(unit.supportKey)) return null
        val shown = unit.shown(preferences.number(unit.key) ?: unit.default, metric)
        return PreferenceControl.Value(unit.key, fieldLabel(unit.label), shown, unit, unit.range(metric), unit.hint(shown, metric))
    }

    fun described(key: String) = if (settings) fieldLabel("${key}Description") else null

    return when (section) {
        PreferenceSection.General -> listOfNotNull(
            engines.takeIf { it.size > 1 }?.let { all ->
                PreferenceControl.Menu("routingEngine", fieldLabel("routingEngine"), all.map { MenuOption(it.integrationId, it.name, translated = false) }, engine?.integrationId)
            },
            PreferenceControl.Toggle("useKnownVehicleLocations", fieldLabel("knownVehicles"), preferences.bool("useKnownVehicleLocations") ?: true, described("knownVehicles")),
            PreferenceControl.Toggle("useKnownParkingLocations", fieldLabel("knownParking"), preferences.bool("useKnownParkingLocations") ?: true, described("knownParking")),
            weight(RoutingWeights.ferries),
        )
        PreferenceSection.Walking -> listOfNotNull(
            weight(RoutingWeights.hills),
            weight(RoutingWeights.litPaths),
            value(ValueUnit.WalkingSpeed),
            toggle("wheelchairAccessible", "wheelchair"),
        )
        PreferenceSection.Cycling -> listOfNotNull(
            if (supported("bicycleType")) {
                PreferenceControl.Menu("bicycleType", fieldLabel("bicycleType"), BICYCLE_TYPES.map { MenuOption(it, fieldLabel("bicycleTypes.$it")) }, preferences.string("bicycleType") ?: "City")
            } else null,
            weight(RoutingWeights.safetyVsSpeed),
            weight(RoutingWeights.hills),
            weight(RoutingWeights.surfaceQuality),
            value(ValueUnit.CyclingSpeed),
        )
        PreferenceSection.Transit -> listOfNotNull(
            value(ValueUnit.MaxWalking),
            if (supported("maxTransfers")) PreferenceControl.Stepper("maxTransfers", fieldLabel("maxTransfers"), preferences.number("maxTransfers")?.toInt() ?: 3, 0..10) else null,
            PreferenceControl.Buffer(
                "transitBufferMinutes", fieldLabel("arriveEarly"), fieldLabel("arriveEarlyDescription"),
                preferences.number("transitBufferMinutes")?.roundToInt() ?: DEFAULT_TRANSIT_BUFFER_MINUTES, 0..5,
            ),
            toggle("wheelchairAccessible", "wheelchair"),
        )
        PreferenceSection.Driving -> listOfNotNull(
            weight(RoutingWeights.highways),
            weight(RoutingWeights.tolls),
            toggle("preferHOV", "hov"),
        )
    }
}

private fun JsonObject.primitive(key: String) = get(key) as? JsonPrimitive

private fun JsonObject.number(key: String) = primitive(key)?.takeUnless { it.isString }?.doubleOrNull

private fun JsonObject.bool(key: String) = primitive(key)?.takeUnless { it.isString }?.booleanOrNull

private fun JsonObject.string(key: String) = primitive(key)?.takeIf { it.isString }?.content?.ifEmpty { null }
