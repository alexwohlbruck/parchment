package app.parchment.lib.layers

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerReorderTest {
    private fun layer(id: String, groupId: String? = null, order: Double = 0.0, custom: Boolean = false) =
        Layer(id, id, "custom", null, order, groupId, true, true, false, null, null, custom = custom)

    private fun group(id: String, parent: String? = null, order: Double = 0.0) = LayerGroup(id, id, null, order, parent, true, true, null, null)

    @Test
    fun ownedRowsGoToReorderAndTemplatesToTheirState() {
        val plan = planReorder(listOf(layer("default:traffic"), layer("mine"), group("g1"), layer("virtual:saved")), "parent")
        assertEquals(listOf(ReorderStateUpdate("default:traffic", "layer", 0, "parent")), plan.stateUpdates)
        assertEquals(listOf(ReorderUpdate("mine", 1, "parent", isLayer = true), ReorderUpdate("g1", 2, null, isLayer = false)), plan.userUpdates)
    }

    @Test
    fun payloadsMatchTheServer() {
        val plan = planReorder(listOf(layer("a"), group("g")), null)
        assertEquals(Json.parseToJsonElement("""{"items":[{"id":"a","order":0,"groupId":null},{"id":"g","order":1}]}"""), reorderBody(plan.userUpdates))
        assertEquals(Json.parseToJsonElement("""{"order":3,"parentGroupId":"p"}"""), ReorderStateUpdate("default:g", "group", 3, "p").patch())
    }

    @Test
    fun aStatePatchAppliesAsTheServerDoes() {
        val row = applyStatePatch(DefaultStateRow("default:x", "layer", hidden = true, groupId = "g"), Json.parseToJsonElement("""{"hidden":null,"order":2,"groupId":null,"showInLayerSelector":false}""") as kotlinx.serialization.json.JsonObject)
        assertNull(row.hidden)
        assertNull(row.groupId)
        assertEquals(2.0, row.order)
        assertEquals(false, row.showInLayerSelector)
    }

    @Test
    fun groupCountsIncludeEveryLayerBelow() {
        val library = LayerLibrary(
            layers = listOf(layer("a", "g1"), layer("b", "g2"), layer("c", "g2"), layer("loose")),
            groups = listOf(group("g1"), group("g2", parent = "g1")),
        )
        assertEquals(3, library.groupTotalLayerCount("g1"))
        assertEquals(2, library.groupTotalLayerCount("g2"))
    }

    @Test
    fun rowsFlattenOpenGroupsAndSearchOpensEverything() {
        val library = LayerLibrary(
            layers = listOf(layer("loose", order = 1.0), layer("inner", "g1", order = 0.0), layer("deep", "g2")),
            groups = listOf(group("g1", order = 0.0), group("g2", parent = "g1", order = 1.0)),
        )
        assertEquals(listOf("g1", "loose"), layerListRows(library, emptySet()).map { it.key })
        assertEquals(listOf("g1" to 0, "inner" to 1, "g2" to 1, "loose" to 0), layerListRows(library, setOf("g1")).map { it.key to it.depth })
        assertEquals(listOf("g1", "g2", "deep"), layerListRows(library, emptySet(), query = "deep").map { it.key })
        assertEquals(listOf("g1", "loose"), layerListRows(library, setOf("g1"), collapsed = "g1").map { it.key })
    }

    @Test
    fun aDropJoinsTheRowAboveOrTheOpenGroupAboveIt() {
        val library = LayerLibrary(
            layers = listOf(layer("a", order = 1.0), layer("b", order = 2.0), layer("inner", "g", order = 0.0)),
            groups = listOf(group("g", order = 0.0)),
        )
        val open = setOf("g")
        val rows = layerListRows(library, open).toMutableList()
        // [g, inner, a, b] → move b to just under g
        rows.add(1, rows.removeAt(3))
        val intoGroup = resolveLayerDrop(rows, 1, open)
        assertEquals("g", intoGroup.parentId)
        assertEquals(listOf("b", "inner"), intoGroup.siblings.map { it.id })

        val top = layerListRows(library, emptySet()).toMutableList()
        // [g, a, b] → b to the top
        top.add(0, top.removeAt(2))
        val drop = resolveLayerDrop(top, 0, emptySet())
        assertNull(drop.parentId)
        assertEquals(listOf("b", "g", "a"), drop.siblings.map { it.id })
    }
}
