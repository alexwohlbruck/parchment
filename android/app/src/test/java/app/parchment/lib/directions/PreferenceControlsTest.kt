package app.parchment.lib.directions

import app.parchment.lib.preferences.defaultRoutingPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's PreferenceRow.test.ts, and the field tables and unit conversions of RoutingModeFields / RoutingGeneralFields. */
class PreferenceControlsTest {
    private fun engine(vararg support: Pair<String, PreferenceSupport>) = RoutingEngine("e", "Engine", support.toMap())
    private fun values(vararg pairs: Pair<String, Any>) = JsonObject(pairs.associate { (k, v) -> k to if (v is Number) JsonPrimitive(v) else JsonPrimitive(v as Boolean) })

    private fun controls(section: PreferenceSection, prefs: JsonObject = values(), engines: List<RoutingEngine> = emptyList(), metric: Boolean = true) =
        preferenceControls(section, prefs, engines, metric)

    private fun control(section: PreferenceSection, key: String, prefs: JsonObject = values(), vararg engines: RoutingEngine) =
        controls(section, prefs, engines.toList()).firstOrNull { it.key == key }

    @Test fun `renders nothing when the engine does not support the preference`() {
        assertNull(control(PreferenceSection.Walking, "hills", engines = arrayOf(engine("hills" to PreferenceSupport.Unsupported))))
        assertNull(control(PreferenceSection.Walking, "hills", engines = arrayOf(engine())))
    }

    @Test fun `renders the neutral label and hint as a slider when the engine takes a weight`() {
        val slider = control(PreferenceSection.Walking, "hills", values("hills" to 0.25)) as PreferenceControl.Slider
        assertEquals("directions.preferences.fields.hills", slider.label)
        assertEquals(0.25, slider.value, 0.0)
        assertEquals("directions.preferences.hints.hills.1", slider.hintKey)
    }

    @Test fun `renders the directional label as a switch when the engine takes a flag`() {
        val switch = control(PreferenceSection.Walking, "hills", engines = arrayOf(engine("hills" to PreferenceSupport.Flag))) as PreferenceControl.WeightSwitch
        assertEquals("directions.preferences.fields.avoidHills", switch.label)
    }

    @Test fun `renders nothing in flag mode for a preference with no on-off reading`() {
        assertNull(control(PreferenceSection.Cycling, "safetyVsSpeed", engines = arrayOf(engine("safetyVsSpeed" to PreferenceSupport.Flag))))
    }

    @Test fun `falls back to the supplied default when the preference is unset`() {
        val slider = control(PreferenceSection.Cycling, "surfaceQuality") as PreferenceControl.Slider
        assertEquals(0.25, slider.value, 0.0)
    }

    @Test fun `shows end captions only when given`() {
        val priority = control(PreferenceSection.Cycling, "safetyVsSpeed") as PreferenceControl.Slider
        assertEquals("directions.preferences.fields.safest" to "directions.preferences.fields.fastest", priority.endLabels)
        assertNull((control(PreferenceSection.Cycling, "hills") as PreferenceControl.Slider).endLabels)
    }

    @Test fun `below - checked when the weight sits under the midpoint`() {
        assertTrue(RoutingWeights.hills.isChecked(0.0))
        assertFalse(RoutingWeights.hills.isChecked(0.5))
    }

    @Test fun `above - checked when the weight sits over the midpoint`() {
        assertTrue(RoutingWeights.litPaths.isChecked(1.0))
        assertFalse(RoutingWeights.litPaths.isChecked(0.0))
        assertFalse(RoutingWeights.litPaths.isChecked(null))
    }

    @Test fun `writes the on-off values, not a boolean`() {
        assertEquals(0.0, RoutingWeights.hills.flag(true), 0.0)
        assertEquals(0.5, RoutingWeights.hills.flag(false), 0.0)
        assertEquals(1.0, RoutingWeights.surfaceQuality.flag(true), 0.0)
        assertEquals(0.25, RoutingWeights.surfaceQuality.flag(false), 0.0)
        assertEquals(0.5, RoutingWeights.highways.flag(false), 0.0)
    }

    @Test fun `reflects a real boolean and hides it when unsupported`() {
        val wheelchair = control(PreferenceSection.Walking, "wheelchairAccessible", values("wheelchairAccessible" to false)) as PreferenceControl.Toggle
        assertEquals("directions.preferences.fields.wheelchair", wheelchair.label)
        assertFalse(wheelchair.checked)
        assertNull(control(PreferenceSection.Driving, "preferHOV", engines = arrayOf(engine("preferHOV" to PreferenceSupport.Unsupported))))
    }

    @Test fun `reads the engine's support levels, with full as a flag`() {
        val metadata = Json.parseToJsonElement("""{"supportedPreferences":{"hills":"range","tolls":"boolean","shortest":"full","litPaths":false}}""").jsonObject
        assertEquals(
            mapOf("hills" to PreferenceSupport.Range, "tolls" to PreferenceSupport.Flag, "shortest" to PreferenceSupport.Flag, "litPaths" to PreferenceSupport.Unsupported),
            RoutingEngine.parseSupportedPreferences(metadata),
        )
        assertNull(RoutingEngine.parseSupportedPreferences(null))
    }

    @Test fun `lists only integrations with an active routing capability as engines`() {
        val integrations = Json.parseToJsonElement(
            """[
              {"integrationId":"graphhopper","name":"GraphHopper","capabilities":[{"id":"routing","active":true,"metadata":{"supportedPreferences":{"hills":"range"}}}]},
              {"integrationId":"valhalla","capabilities":[{"id":"routing","active":true}]},
              {"integrationId":"off","name":"Off","capabilities":[{"id":"routing","active":false}]},
              {"integrationId":"weather","name":"Weather","capabilities":[{"id":"weather","active":true}]}
            ]""",
        ).jsonArray
        assertEquals(
            listOf(
                RoutingEngine("graphhopper", "GraphHopper", mapOf("hills" to PreferenceSupport.Range)),
                RoutingEngine("valhalla", "valhalla", null),
            ),
            RoutingEngine.fromIntegrations(integrations),
        )
    }

    @Test fun `accepts only an empty or object custom model`() {
        assertNull(customModelErrorKey("  "))
        assertNull(customModelErrorKey("""{"priority":[]}"""))
        assertEquals("directions.preferences.customModelObject", customModelErrorKey("[1, 2]"))
        assertEquals("directions.preferences.customModelInvalid", customModelErrorKey("{ priority"))
    }

    @Test fun `caps the hint at its last stop`() {
        assertEquals("directions.preferences.hints.ferries.0", preferenceHintKey("ferries", 0.1))
        assertEquals("directions.preferences.hints.ferries.2", preferenceHintKey("ferries", 0.5))
        assertEquals("directions.preferences.hints.ferries.4", preferenceHintKey("ferries", 1.0))
    }

    @Test fun `lists each section's fields in the web's order`() {
        val defaults = defaultRoutingPreferences()
        fun keys(section: PreferenceSection) = controls(section, defaults.merged(section.modeKey)).map { it.key }
        assertEquals(listOf("useKnownVehicleLocations", "useKnownParkingLocations", "ferries"), keys(PreferenceSection.General))
        assertEquals(listOf("hills", "litPaths", "walkingSpeed", "wheelchairAccessible"), keys(PreferenceSection.Walking))
        assertEquals(listOf("bicycleType", "safetyVsSpeed", "hills", "surfaceQuality", "cyclingSpeed"), keys(PreferenceSection.Cycling))
        assertEquals(listOf("maxWalkingDistance", "maxTransfers", "transitBufferMinutes", "wheelchairAccessible"), keys(PreferenceSection.Transit))
        assertEquals(listOf("highways", "tolls", "preferHOV"), keys(PreferenceSection.Driving))
    }

    @Test fun `offers the engine menu only with more than one engine, defaulting to the first`() {
        val two = listOf(RoutingEngine("a", "A"), RoutingEngine("b", "B"))
        val menu = controls(PreferenceSection.General, values(), two).first() as PreferenceControl.Menu
        assertEquals("a", menu.selected)
        assertEquals(listOf("A", "B"), menu.options.map { it.label })
        assertFalse(controls(PreferenceSection.General, values(), two.take(1)).any { it.key == "routingEngine" })
    }

    @Test fun `reads support from the engine the rider picked`() {
        val engines = listOf(RoutingEngine("a", "A"), RoutingEngine("b", "B", mapOf("litPaths" to PreferenceSupport.Range)))
        val prefs = JsonObject(mapOf("routingEngine" to JsonPrimitive("b")))
        assertEquals(listOf("litPaths"), controls(PreferenceSection.Walking, prefs, engines).map { it.key })
    }

    @Test fun `checks max walking against the engine's maxWalkDistance key`() {
        assertNull(control(PreferenceSection.Transit, "maxWalkingDistance", engines = arrayOf(engine("maxWalkingDistance" to PreferenceSupport.Range))))
        assertTrue(control(PreferenceSection.Transit, "maxWalkingDistance", engines = arrayOf(engine("maxWalkDistance" to PreferenceSupport.Range))) is PreferenceControl.Value)
    }

    @Test fun `always shows the arrive-early slider, cutting it fine at 0`() {
        val buffer = control(PreferenceSection.Transit, "transitBufferMinutes", engines = arrayOf(engine())) as PreferenceControl.Buffer
        assertEquals(2, buffer.value)
        assertEquals("directions.preferences.fields.minutes", buffer.hintKey)
        assertEquals("directions.preferences.fields.cutItFine", buffer.copy(value = 0).hintKey)
    }

    @Test fun `adds descriptions in settings only`() {
        val planner = preferenceControls(PreferenceSection.General, values(), emptyList(), true)
        val settings = preferenceControls(PreferenceSection.General, values(), emptyList(), true, settings = true)
        assertNull((planner[0] as PreferenceControl.Toggle).description)
        assertEquals("directions.preferences.fields.knownVehiclesDescription", (settings[0] as PreferenceControl.Toggle).description)
    }

    @Test fun `stores walking speed in kph, shown in mph to half a mile an hour`() {
        assertEquals(3.2, ValueUnit.WalkingSpeed.shown(5.1, metric = false), 1e-9)
        assertEquals(4.8, ValueUnit.WalkingSpeed.stored(3.0, metric = false), 1e-9)
        assertEquals(5.1, ValueUnit.WalkingSpeed.shown(5.1, metric = true), 0.0)
        assertEquals(0.5..6.0, ValueUnit.WalkingSpeed.range(metric = false))
        assertEquals(0.5, ValueUnit.WalkingSpeed.step, 0.0)
        val walking = control(PreferenceSection.Walking, "walkingSpeed") as PreferenceControl.Value
        assertEquals("5.1 kph", walking.hint)
    }

    @Test fun `converts cycling speed to whole miles an hour`() {
        assertEquals(11.0, ValueUnit.CyclingSpeed.shown(18.0, metric = false), 0.0)
        assertEquals(18.0, ValueUnit.CyclingSpeed.stored(11.0, metric = false), 0.0)
        assertEquals(10.0..35.0, ValueUnit.CyclingSpeed.range(metric = true))
        assertEquals(5.0..22.0, ValueUnit.CyclingSpeed.range(metric = false))
    }

    @Test fun `stores max walking in metres`() {
        assertEquals(1.0, ValueUnit.MaxWalking.shown(1000.0, metric = true), 0.0)
        assertEquals(0.6, ValueUnit.MaxWalking.shown(1000.0, metric = false), 1e-9)
        assertEquals(2500.0, ValueUnit.MaxWalking.stored(2.5, metric = true), 0.0)
        assertEquals(1609.0, ValueUnit.MaxWalking.stored(1.0, metric = false), 0.0)
        assertEquals(0.1..6.2, ValueUnit.MaxWalking.range(metric = false))
        val shown = preferenceControls(PreferenceSection.Transit, values(), emptyList(), metric = false).first() as PreferenceControl.Value
        assertEquals("0.6 mi", shown.hint)
    }
}
