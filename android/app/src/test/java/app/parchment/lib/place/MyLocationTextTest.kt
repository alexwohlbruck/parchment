package app.parchment.lib.place

import app.parchment.lib.guidance.DistanceUnit
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MyLocationTextTest {
    private val here = Coordinates(35.227123, -80.843129)

    @Test fun labelPrefersNameThenAddressThenCoordinates() {
        assertNull(myLocationLabel(null, null))
        assertEquals("35.22712, -80.84313", myLocationLabel(null, here))
        val addressed = pointPlace(here).copy(address = AttributedValue(Address(street1 = "100 N Tryon St", locality = "Charlotte"), "osm"))
        assertEquals("100 N Tryon St, Charlotte", myLocationLabel(addressed, here))
        val named = addressed.copy(name = AttributedValue("Bank of America Plaza", "osm"))
        assertEquals("Bank of America Plaza", myLocationLabel(named, here))
        val outside = addressed.copy(id = "coords/35.2271/-80.8431", name = AttributedValue("35.2271, -80.8431", "geocoding"))
        assertEquals("100 N Tryon St, Charlotte", myLocationLabel(outside, here))
    }

    @Test fun accuracyRoundsAsTheBanner() {
        assertEquals("10", myLocationAccuracy(12.0, metric = true)?.value)
        assertEquals(DistanceUnit.Ft, myLocationAccuracy(9.0, metric = false)?.unit)
        assertEquals("30", myLocationAccuracy(9.0, metric = false)?.value)
        assertNull(myLocationAccuracy(-1.0, metric = true))
    }
}
