package app.parchment.lib.canvas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasBodyTest {
    private fun body(json: String) = CanvasBody(Json.parseToJsonElement(json).jsonObject)

    private val sample = body(
        """{"layers":[{"id":"l1","kind":"data","visible":true,"extra":1},{"id":"l2","kind":"route","visible":false}],
           "annotations":[{"id":"a1","tool":"pin","positions":[[1,2]],"future":{"x":true}},{"id":"a2","tool":"line","positions":[[0,0],[1,1]]}],
           "groups":[{"id":"g1","name":"G","visible":true,"children":["a2"]}],
           "order":["l1","g1","l2","a1"],"topLevelUnknown":"kept"}""",
    )

    @Test
    fun unknownFieldsSurviveAnEdit() {
        val edited = patchAnnotation(sample, "a1", mapOf("label" to JsonPrimitive("Home")))
        assertEquals("kept", (edited.json["topLevelUnknown"] as JsonPrimitive).content)
        assertEquals(1, ((edited.layers[0].json["extra"]) as JsonPrimitive).content.toInt())
        assertEquals(JsonObject(mapOf("x" to JsonPrimitive(true))), edited.annotations[0].json["future"])
        assertEquals("Home", edited.annotations[0].label)
        assertNotSame(sample.json, edited.json)
    }

    @Test
    fun stackReadsOrderThenLooseItems() {
        val stack = canvasStack(sample)
        assertEquals(listOf("l1", "g1", "l2", "a1"), stack.map { it.id })
        assertEquals(listOf("a2"), (stack[1] as StackGroup).children.map { it.id })
        val drawn = stackDrawOrder(stack)
        assertEquals(listOf("l1", "a2", "l2", "a1"), drawn.map { it.item.id })
        assertEquals(listOf(true, true, false, true), drawn.map { it.visible })
    }

    @Test
    fun noOrderReadsLayersThenMarks() {
        val bare = body("""{"layers":[{"id":"l1","kind":"data"}],"annotations":[{"id":"a1","tool":"pin","positions":[[0,0]]}]}""")
        assertEquals(listOf("l1", "a1"), canvasStack(bare).map { it.id })
    }

    @Test
    fun hiddenGroupHidesItsContents() {
        val hidden = patchGroup(sample, "g1", mapOf("visible" to JsonPrimitive(false)))
        assertEquals(false, stackDrawOrder(canvasStack(hidden)).first { it.item.id == "a2" }.visible)
    }

    @Test
    fun moveIntoAndOutOfGroups() {
        val into = moveInStack(sample, "a1", "g1", 0)
        assertEquals(listOf("a1", "a2"), into.groups[0].children)
        assertEquals(listOf("l1", "g1", "l2"), into.order)
        val out = moveInStack(into, "a2", null, 0)
        assertEquals(listOf("a2", "l1", "g1", "l2"), out.order)
        assertEquals(listOf("a1"), out.groups[0].children)
    }

    @Test
    fun groupCantGoInsideItself() {
        assertTrue(moveInStack(sample, "g1", "g1", 0).json === sample.json)
    }

    @Test
    fun dissolveKeepsContentsInPlace() {
        val flat = dissolveGroup(sample, "g1")
        assertEquals(listOf("l1", "a2", "l2", "a1"), flat.order)
        assertTrue(flat.groups.isEmpty())
    }

    @Test
    fun removeDropsFromStackAndGroups() {
        val removed = removeAnnotation(sample, "a2")
        assertEquals(listOf("a1"), removed.annotations.map { it.id })
        assertTrue(removed.groups[0].children.isEmpty())
    }

    @Test
    fun addFilesInDestinationAndOpensIt() {
        val folded = patchGroup(sample, "g1", mapOf("collapsed" to JsonPrimitive(true)))
        val added = addAnnotation(folded, Json.parseToJsonElement("""{"id":"a3","tool":"pin","positions":[[0,0]]}""").jsonObject, "g1")
        assertEquals(listOf("a2", "a3"), added.groups[0].children)
        assertEquals(false, added.groups[0].collapsed)
    }

    @Test
    fun newIdsHaveTheirPrefix() {
        assertTrue(Regex("^an-[0-9a-z]{8}$").matches(newCanvasId("an")))
    }

    @Test
    fun cameraIsRoundedAndCleared() {
        val camera = savedCamera(-80.12345678, 35.98765432, 12.3456, 0.0, 30.04)
        assertEquals(CanvasCamera(-80.123457, 35.987654, 12.35, 0.0, 30.0), camera)
        val set = setCamera(sample, camera)
        assertEquals(camera, set.camera)
        assertNull(setCamera(set, null).camera)
        assertNull(setCamera(set, null).json["camera"])
    }

    @Test
    fun olderBodyGainsAnAnnotationsBucket() {
        assertEquals(emptyList<CanvasAnnotation>(), openCanvasBody(Json.parseToJsonElement("""{"layers":[]}""").jsonObject).annotations)
        assertTrue(openCanvasBody(null).json.containsKey("annotations"))
    }

    @Test
    fun dropLandsInsideAnOpenGroupAbove() {
        val rows = stackRows(canvasStack(sample))
        assertEquals(listOf("l1", "g1", "a2", "l2", "a1"), rows.map { it.key })
        val moved = rows.toMutableList().apply { add(2, removeAt(4)) }
        assertEquals("g1" to 0, resolveStackDrop(moved, 2))
    }
}
