package app.parchment.lib.vehicles

import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.isoString
import app.parchment.types.Coordinates
import app.parchment.types.UserVehicle
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 20f's rules, with the web's vehicles.store.ts cases. */
class VehiclesTest {
    private val t = Translate { key, args, _ -> if (args.isEmpty()) key else "$key(${args.values.joinToString()})" }
    private val now = 1_767_323_045_000L
    private fun car(id: String, active: Boolean = false, updatedAgoMs: Long? = null, name: String? = null) =
        UserVehicle(id, "car", name = name, isActive = active, lastKnownLocation = updatedAgoMs?.let { Coordinates(1.0, 2.0) }, locationUpdatedAt = updatedAgoMs?.let { isoString(now - it) })

    @Test
    fun routingModeSplitsDrivingFromBiking() {
        assertEquals(listOf("driving", "driving", "driving", "biking", "biking", "biking", "biking"), Vehicles.TYPES.map(Vehicles::routingMode))
        assertTrue(Vehicles.isFuelled("moped"))
        assertFalse(Vehicles.isFuelled("e-bike"))
    }

    @Test
    fun displayNameFallsBackToTheTypeLabel() {
        assertEquals("Blue", Vehicles.displayName(car("1", name = "Blue"), t))
        assertEquals("settings.vehicles.types.car", Vehicles.displayName(car("1", name = ""), t))
    }

    @Test
    fun stalenessBoundaries() {
        val hour = 3_600_000L
        assertEquals(VehicleStaleness.Unknown, Vehicles.staleness(car("1"), now))
        assertEquals(VehicleStaleness.Fresh, Vehicles.staleness(car("1", updatedAgoMs = 2 * hour - 1_000), now))
        assertEquals(VehicleStaleness.Aging, Vehicles.staleness(car("1", updatedAgoMs = 2 * hour), now))
        assertEquals(VehicleStaleness.Stale, Vehicles.staleness(car("1", updatedAgoMs = 24 * hour), now))
        assertEquals(VehicleStaleness.VeryStale, Vehicles.staleness(car("1", updatedAgoMs = 168 * hour), now))
        assertTrue(VehicleStaleness.Aging.isRecent)
        assertFalse(VehicleStaleness.Stale.isRecent)
    }

    @Test
    fun aNewActiveVehicleDeactivatesOnlyItsOwnMode() {
        val bike = UserVehicle("b", "bike", isActive = true)
        val next = Vehicles.deactivatingOthers(listOf(car("1", active = true), bike, car("2", active = true)), car("2", active = true))
        assertEquals(listOf(false, true, true), next.map { it.isActive })
        assertEquals(listOf("1", "2", "b"), Vehicles.settingsOrder(listOf(bike, car("1"), car("2"))).map { it.id })
    }

    @Test
    fun locationLabelAndPlannerShape() {
        assertEquals("settings.vehicles.location.notSet", Vehicles.locationLabel(car("1"), t, now))
        assertEquals("settings.vehicles.location.updated(settings.vehicles.time.justNow)", Vehicles.locationLabel(car("1", updatedAgoMs = 10_000), t, now))
        assertEquals("settings.vehicles.location.updated(settings.vehicles.time.hoursAgo(3))", Vehicles.locationLabel(car("1", updatedAgoMs = 3 * 3_600_000L), t, now))
        val located = Vehicles.located(listOf(car("1", updatedAgoMs = 1), car("2")))
        assertEquals(1, located.size)
        assertEquals("1", located[0]["id"]!!.jsonPrimitive.content)
        assertEquals(1.0, located[0]["location"]!!.jsonObject["lat"]!!.jsonPrimitive.content.toDouble(), 0.0)
    }
}
