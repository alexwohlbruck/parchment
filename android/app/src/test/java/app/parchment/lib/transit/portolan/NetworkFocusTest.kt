package app.parchment.lib.transit.portolan

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The web's `isolation.test.ts`, `route-token.test.ts` and the trip network modes. */
class NetworkFocusTest {
    private val at = ServiceHour(0, 15)
    private val network = IsolationView(route = null, networkDimmed = false, dim = 0.25, at = at)
    private val isolated = network.copy(route = "A")
    private val isA = routeFilter("A", at)
    private fun j(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun arr(vararg items: JsonElement) = JsonArray(items.toList())
    private fun n(v: Number) = JsonPrimitive(v)

    @Test fun `leaves the network at its own opacity, or dims all of it`() {
        assertEquals(n(0.9), isolationOpacity(n(0.9), network))
        assertEquals(arr(JsonPrimitive("*"), n(0.9), n(0.25)), isolationOpacity(n(0.9), network.copy(networkDimmed = true)))
    }

    @Test fun `keeps the isolated route at full strength and dims the rest, per feature`() {
        assertEquals(arr(JsonPrimitive("*"), n(0.9), arr(JsonPrimitive("case"), isA, n(1), n(0.25))), isolationOpacity(n(0.9), isolated))
    }

    @Test fun `multiplies each zoom stop and keeps the interpolate on top`() {
        val boost = arr(JsonPrimitive("case"), isA, n(ISOLATION_WIDTH), n(ISOLATION_THIN))
        val out = isolationWidth(j("""["interpolate",["linear"],["zoom"],10,1,16,4]"""), isolated)
        assertEquals(arr(JsonPrimitive("interpolate"), j("""["linear"]"""), j("""["zoom"]"""), n(10), arr(JsonPrimitive("*"), n(1), boost), n(16), arr(JsonPrimitive("*"), n(4), boost)), out)
        assertEquals(arr(JsonPrimitive("*"), n(3), boost), isolationWidth(n(3), isolated))
        val odd = j("""["step",["zoom"],1,12,2]""")
        assertSame(odd, isolationWidth(odd, isolated))
        assertEquals(n(3), isolationWidth(n(3), network))
    }

    @Test fun `zeroes the isolated route's offset and keeps a missing one missing`() {
        assertEquals(arr(JsonPrimitive("case"), isA, n(0), n(4)), isolationOffset(n(4), isolated))
        assertEquals(n(4), isolationOffset(n(4), network))
        assertNull(isolationOffset(null, isolated))
    }

    @Test fun `matches a route token exactly and reads its own slot through ridx`() {
        assertEquals(j("""["in",",A,",["concat",",",["coalesce",["get","routes"],""],","]]"""), routeFilter("A", null))
        val timed = routeFilter("A", at).toString()
        assertEquals(true, timed.contains(""""index-of",";A=""""))
        assertEquals(true, timed.contains("43"))
    }

    @Test fun `picks the feed-prefixed token whose ribbons cover the route`() {
        val path = listOf(-80.84 to 35.22, -80.85 to 35.23)
        val ribbons = listOf(
            RibbonFeature("2,f3:2", listOf(listOf(-80.84 to 35.22, -80.85 to 35.23))),
            RibbonFeature("2", listOf(listOf(-73.9 to 40.7))),
        )
        val candidates = routeTokenCandidates(ribbons, "2", path)
        assertEquals(listOf(RouteTokenCandidate("2", true, 2), RouteTokenCandidate("f3:2", false, 2)), candidates)
        assertEquals("2", pickRouteToken(candidates))
        assertEquals("f3:2", pickRouteToken(listOf(RouteTokenCandidate("2", true, 0), RouteTokenCandidate("f3:2", false, 1))))
        assertNull(pickRouteToken(listOf(RouteTokenCandidate("2", true, 0), RouteTokenCandidate("f3:2", false, 0))))
        assertEquals("f3:2", pickRouteToken(listOf(RouteTokenCandidate("f3:2", false, 0))))
    }

    @Test fun `dims under a transit trip, hides under any other, and leaves a line page alone`() {
        assertEquals(NetworkMode.Dimmed, networkMode(false, listOf("walking", "transit")))
        assertEquals(NetworkMode.Hidden, networkMode(false, listOf("driving")))
        assertEquals(NetworkMode.Normal, networkMode(true, listOf("driving")))
        assertEquals(NetworkMode.Normal, networkMode(false, null))
        assertEquals(0.42, networkDim(dark = true), 0.0)
    }

    @Test fun `dims and thins the route too once an override line draws its real geometry, and keeps its slot`() {
        val overridden = isolated.copy(overridden = true)
        assertEquals(arr(JsonPrimitive("*"), n(0.9), n(0.25)), isolationOpacity(n(0.9), overridden))
        assertEquals(arr(JsonPrimitive("*"), n(3), n(ISOLATION_THIN)), isolationWidth(n(3), overridden))
        assertEquals(n(4), isolationOffset(n(4), overridden))
    }

    @Test fun `probes a line at evenly spread stops, ends included`() {
        val stops = (0 until 20).map { it.toDouble() to 0.0 }
        assertEquals(listOf(0.0, 3.0, 5.0, 8.0, 11.0, 14.0, 16.0, 19.0), probesAlong(stops).map { it.first })
        assertEquals(listOf(0.0 to 0.0), probesAlong(listOf(0.0 to 0.0)))
        assertEquals(emptyList<LngLat>(), probesAlong(emptyList()))
    }

    @Test fun `widens narrowed station dots by the isolation width`() {
        val base = j("""["interpolate",["linear"],["zoom"],11,0.38,14,1]""")
        assertEquals(j("""["interpolate",["linear"],["zoom"],11,["*",0.38,2.0],14,["*",1,2.0]]"""), narrowedMarkerSize(base))
    }

    private val ends = listOf(DrawnStop("A", 1.0, 2.0, emptyList()), DrawnStop("B", 3.0, 4.0, emptyList()))
    private fun route(id: String) = FocusRoute(listOf(id), DrawnRoute("112233", null, ends))
    private val along = listOf(1.0 to 2.0, 3.0 to 4.0)

    @Test fun `isolates an open line by its token, and draws it only once the search has settled`() {
        assertEquals(NetworkPlan(isolated = "f3:7", stops = along), planLine(route("7"), settled = true) { id, probes -> "f3:$id".takeIf { probes == along } })
        assertEquals(NetworkPlan(), planLine(route("7"), settled = false) { _, _ -> null })
        assertEquals(NetworkPlan(drawn = listOf(route("7").drawn)), planLine(route("7"), settled = true) { _, _ -> null })
    }

    @Test fun `keeps a trip's legs the network has, and draws the others once settled`() {
        val token = { id: String, _: List<LngLat> -> "f3:7".takeIf { id == "7" } }
        val found = listOf(TripLeg(listOf("f3:7"), along))
        assertEquals(NetworkPlan(legs = found), planTrip(listOf(route("7"), route("x")), settled = false, token))
        assertEquals(NetworkPlan(legs = found, drawn = listOf(route("x").drawn)), planTrip(listOf(route("7"), route("x")), settled = true, token))
        assertEquals(NetworkPlan(), planTrip(emptyList(), settled = true, token))
    }
}
