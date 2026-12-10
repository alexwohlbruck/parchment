package app.parchment.lib.map.accessibility

import app.parchment.lib.map.accessibility.MapFeatureKind.Result
import app.parchment.lib.map.accessibility.MapFeatureKind.Saved
import app.parchment.lib.map.accessibility.MapFeatureKind.Selected
import app.parchment.lib.map.accessibility.MapFeatureKind.Stop
import app.parchment.lib.map.accessibility.MapFeatureKind.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Test

class MapFeatureOrderTest {
    private fun spot(kind: MapFeatureKind, x: Float, y: Float, id: String) = MapFeatureSpot(kind, x, y, id)
    private fun ids(spots: List<MapFeatureSpot<String>>) = spots.map { it.item }

    @Test fun readsByKindThenListOrder() {
        val spots = listOf(
            spot(Saved, 50f, 50f, "saved"),
            spot(Result, 90f, 90f, "result-1"),
            spot(Result, 10f, 10f, "result-2"),
            spot(Stop, 20f, 20f, "to"),
            spot(Selected, 70f, 70f, "selected"),
            spot(Stop, 30f, 30f, "from"),
        )
        assertEquals(listOf("selected", "to", "from", "result-1", "result-2", "saved"), ids(orderMapFeatures(spots, 100f, 100f)))
    }

    @Test fun dropsWhatIsOffScreen() {
        val spots = listOf(spot(Result, -1f, 50f, "left"), spot(Result, 50f, 101f, "below"), spot(Result, 50f, 50f, "in"))
        assertEquals(listOf("in"), ids(orderMapFeatures(spots, 100f, 100f)))
    }

    @Test fun capsKeepingPinnedThenNearestTheCentre() {
        val spots = listOf(
            spot(Result, 0f, 0f, "far"),
            spot(Result, 48f, 48f, "near"),
            spot(Stop, 0f, 100f, "stop"),
            spot(Saved, 60f, 60f, "mid"),
        )
        assertEquals(listOf("stop", "near", "mid"), ids(orderMapFeatures(spots, 100f, 100f, max = 3)))
    }

    @Test fun vehiclesReadNearestTheCentreFirst() {
        val spots = listOf(spot(Vehicle, 0f, 0f, "edge"), spot(Vehicle, 50f, 50f, "centre"), spot(Vehicle, 30f, 30f, "between"))
        assertEquals(listOf("centre", "between", "edge"), ids(orderMapFeatures(spots, 100f, 100f)))
    }

    @Test fun labelSkipsEmptyParts() {
        assertEquals("Blue Bottle Coffee, Café, 0.4 mi", featureLabel("Blue Bottle Coffee", null, "Café", " ", "0.4 mi"))
    }
}
