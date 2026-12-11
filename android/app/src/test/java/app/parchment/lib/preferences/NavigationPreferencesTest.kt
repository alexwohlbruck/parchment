package app.parchment.lib.preferences

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The parse and defaults of the web's navigation-preferences.store.test.ts and lib/preferences/navigation-preferences.ts. */
class NavigationPreferencesTest {
    private fun json(text: String) = Json.parseToJsonElement(text)
    private fun RoutingPreferenceSlices.number(mode: String, key: String) = this.mode[mode]!![key]!!.jsonPrimitive.double

    @Test fun `reads routing preferences saved by older versions`() {
        val routing = parseRoutingPreferences(json("""{"ferries":0.25,"hills":0.2}"""))
        assertEquals(0.25, routing.general["ferries"]!!.jsonPrimitive.double, 0.0)
        assertEquals(0.2, routing.number("walking", "hills"), 0.0)
        assertEquals(0.2, routing.number("driving", "hills"), 0.0)
    }

    @Test fun `keeps the stored slices over the defaults`() {
        val routing = parseRoutingPreferences(json("""{"general":{},"mode":{"transit":{"transitBufferMinutes":5}}}"""))
        assertEquals(5, routing.transitBufferMinutes)
        assertEquals(3.0, routing.number("transit", "maxTransfers"), 0.0)
        assertEquals(0.5, routing.number("walking", "hills"), 0.0)
    }

    @Test fun `writes shared keys to general and the rest to the mode`() {
        val routing = defaultRoutingPreferences()
            .with("transit", "transitBufferMinutes", JsonPrimitive(4))
            .with("transit", "ferries", JsonPrimitive(0.1))
        assertEquals(4, routing.transitBufferMinutes)
        assertEquals(0.1, routing.general["ferries"]!!.jsonPrimitive.double, 0.0)
        assertNull(routing.mode["transit"]!!["ferries"])
        assertEquals(0.1, routing.merged("transit")["ferries"]!!.jsonPrimitive.double, 0.0)
    }

    @Test fun `keeps excluded modes in a stable order`() {
        val excluded = withModeEnabled(withModeEnabled(emptyList(), "driving", false), "transit", false)
        assertEquals(listOf("transit", "driving"), excluded)
        assertEquals(listOf("transit"), withModeEnabled(excluded, "driving", true))
    }

    @Test fun `takes the account values over the device's`() {
        val prefs = NavigationPreferences.parse(
            json("""{"excludedModes":["rideshare"],"sortPreference":"cheapest","routing":{"general":{},"mode":{"transit":{"transitBufferMinutes":5}}}}"""),
        )
        assertEquals(listOf("rideshare"), prefs.excludedModes)
        assertEquals("cheapest", prefs.sortPreference)
        assertEquals(5, prefs.routing.transitBufferMinutes)
    }

    @Test fun `keeps the device's values for keys the account never saved`() {
        val device = NavigationPreferences(excludedModes = listOf("rideshare"), sortPreference = "least_walking")
        val prefs = NavigationPreferences.parse(json("""{"routing":{"general":{},"mode":{}}}"""), device)
        assertEquals(listOf("rideshare"), prefs.excludedModes)
        assertEquals("least_walking", prefs.sortPreference)
    }

    @Test fun `round-trips through the synced shape`() {
        val prefs = NavigationPreferences(listOf("driving"), "greenest", defaultRoutingPreferences().with("walking", "hills", JsonPrimitive(0)))
        val stored = prefs.toJson()
        assertEquals(setOf("excludedModes", "sortPreference", "routing"), stored.keys)
        assertEquals(setOf("general", "mode"), stored["routing"]!!.jsonObject.keys)
        assertEquals(prefs, NavigationPreferences.parse(stored))
        assertNull(NavigationPreferences.parse(NavigationPreferences().toJson()).sortPreference)
    }

    @Test fun `asks a rider to run only when they walk at a normal pace on their feet`() {
        val defaults = defaultRoutingPreferences()
        assertEquals(RUN_PACE_FACTOR, runPaceFactor(defaults)!!, 0.0)
        assertNull(runPaceFactor(defaults.with("walking", "walkingSpeed", JsonPrimitive(4))))
        assertNull(runPaceFactor(defaults.with("transit", "wheelchairAccessible", JsonPrimitive(true))))
    }
}
