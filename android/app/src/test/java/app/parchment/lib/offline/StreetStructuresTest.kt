package app.parchment.lib.offline

import app.parchment.lib.offline.streets.StreetGraph
import app.parchment.lib.offline.streets.StreetRouter
import app.parchment.lib.offline.streets.pathStructures
import app.parchment.lib.offline.streets.traversed
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class StreetStructuresTest {
    private val bridge = Json.parseToJsonElement("""{"edge":0,"kind":"bridge","startDistance":20,"endDistance":80,"profile":[[20,12,null],[80,24,8]]}""").jsonObject

    @Test fun cutsAndReversesSparseProfiles() {
        val part = bridge.traversed(50.0, 90.0, 3.0, true)!!
        assertFalse("edge" in part)
        assertEquals(13.0, part.getValue("startDistance").jsonPrimitive.double, 0.001)
        assertEquals(43.0, part.getValue("endDistance").jsonPrimitive.double, 0.001)
        val profile = part.getValue("profile").jsonArray
        assertEquals(24, profile.first().jsonArray[1].jsonPrimitive.int)
        assertEquals(18.0, profile.last().jsonArray[1].jsonPrimitive.double, 0.001)
        assertEquals(JsonNull, profile.last().jsonArray[2])
        assertNull(bridge.traversed(80.0, 95.0, 0.0))
    }

    @Test fun reverseAndTrimKeepEdgeAlignment() {
        val pkg = CorridorFixture.pkg()
        val path = listOf(StreetRouter.Step(0, true))
        assertNull(StreetGraph(pkg).pathStructures(path))
        assertEquals(emptyList<JsonObject>(), StreetGraph(pkg.copy(structures = emptyList())).pathStructures(path))
        val graph = StreetGraph(pkg.copy(structures = listOf(bridge)))
        val part = graph.pathStructures(path, approach = 5.0, trim = 10.0)!!.single()
        assertEquals(115.0, part.getValue("startDistance").jsonPrimitive.double, 0.2)
        assertEquals(175.0, part.getValue("endDistance").jsonPrimitive.double, 0.2)
    }
}
