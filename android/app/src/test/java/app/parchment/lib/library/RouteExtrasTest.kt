package app.parchment.lib.library

import app.parchment.lib.canvas.CanvasStyleLayer
import app.parchment.types.RouteWaypoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteArrowsTest {
    private val a = RouteWaypoint(0.0, 0.0)
    private val b = RouteWaypoint(0.0, 1.0)
    private val c = RouteWaypoint(1.0, 1.0)

    @Test fun `a retraced leg gets one two-headed arrow`() {
        val legs = listOf(
            listOf(listOf(0.0, 0.0), listOf(1.0, 0.0)), listOf(listOf(1.0, 0.0), listOf(1.0, 1.0)),
            listOf(listOf(1.0, 1.0), listOf(1.0, 0.0)), listOf(listOf(1.0, 0.0), listOf(0.0, 0.0)),
        )
        val pieces = routeArrowPieces(legs, listOf(a, b, c, b, a), emptyList())
        assertEquals(listOf(true, true), pieces.map { it.bidirectional })
        assertEquals(listOf(legs[0], legs[1]), pieces.map { it.coordinates })
    }

    @Test fun `without legs the whole line is one way`() {
        val line = listOf(listOf(0.0, 0.0), listOf(1.0, 0.0))
        assertEquals(listOf(ArrowPiece(line, false)), routeArrowPieces(emptyList(), listOf(a, b), line))
        assertEquals(edgeKey(a, b), edgeKey(b, a))
    }
}

class RouteParamsTest {
    private val metadata = JsonObject(mapOf("name" to JsonPrimitive("Loop"), "iconColor" to JsonPrimitive("cobalt")))
    private val body = Json.parseToJsonElement("""{"waypoints":[],"geometry":[[0,0],[1,1]],"stats":{"distance":1200,"duration":900}}""").jsonObject

    @Test fun `round trips through the queue payload`() {
        val params = RouteParams("cycling", "user-e2ee", metadata, body)
        assertEquals(params, RouteParams.from(params.json()))
    }

    @Test fun `a shareable local row shows its stats, a private one keeps them sealed`() {
        val shareable = RouteParams("walking", "server-key", metadata, body).local("offline-1", "t")
        assertEquals(1200.0, shareable.distance!!, 0.0)
        assertEquals("Loop", shareable.name)
        assertNull(RouteParams("walking", "user-e2ee", metadata, body).local("offline-2", "t").distance)
    }
}

class CanvasStyleLayerTest {
    private val fields = Json.parseToJsonElement("""{"name":"Trails","icon":"Route","visible":true,"configuration":{"id":"trails"},"engine":["maplibre"],"type":"custom"}""").jsonObject

    @Test fun `a designed layer is appended, then replaced in place`() {
        val layer = CanvasStyleLayer.make("cl1", fields)
        assertNull(layer["type"])
        val body = CanvasStyleLayer.upsert(layer, JsonObject(mapOf("layers" to JsonArray(listOf(JsonObject(mapOf("id" to JsonPrimitive("x"), "kind" to JsonPrimitive("data"))))))))
        assertEquals(2, (body["layers"] as JsonArray).size)
        assertEquals("Trails", CanvasStyleLayer.find("cl1", body)?.get("name")?.jsonPrimitive?.content)
        val renamed = CanvasStyleLayer.make("cl1", JsonObject(fields + ("name" to JsonPrimitive("Paths"))))
        assertEquals(2, (CanvasStyleLayer.upsert(renamed, body)["layers"] as JsonArray).size)
        assertNull(CanvasStyleLayer.find("x", body))
    }
}
