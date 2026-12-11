package app.parchment.lib.layers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun layer(id: String, order: Double = 0.0, groupId: String? = null, isSubLayer: Boolean = false, archivedAt: String? = null) =
    Layer(id, id, LayerType.CUSTOM, null, order, groupId, true, false, isSubLayer, null, archivedAt)

private fun group(id: String, order: Double = 0.0, parentGroupId: String? = null, archivedAt: String? = null, visible: Boolean = false, basemapGroup: String? = null) =
    LayerGroup(id, id, null, order, parentGroupId, true, visible, null, archivedAt, basemapGroup)

private fun List<LibraryItem>.ids() = map { it.id }

/** Ported from `web/src/lib/layers/layer-tree.test.ts`. */
class LayerTreeTest {
    private val groups = listOf(group("rail", 1.0, "transit"), group("transit", 0.0), group("bus", 0.0, "transit"))
    private val layers = listOf(
        layer("l-ungrouped", 1.0),
        layer("l-bus-2", 1.0, "bus"),
        layer("l-bus-1", 0.0, "bus"),
        layer("l-rail", 0.0, "rail"),
        layer("l-sub", 0.0, isSubLayer = true),
    )

    @Test
    fun `nests children under their parent and orders both levels and each group's layers`() {
        val tree = buildGroupTree(layers, groups)
        assertEquals(listOf("transit"), tree.map { it.id })
        assertEquals(listOf("bus", "rail"), tree[0].children.map { it.id })
        assertEquals(listOf("l-bus-1", "l-bus-2"), tree[0].children[0].layers.ids())
        assertEquals(listOf("l-rail"), findGroupNode("rail", tree)?.layers?.ids())
        assertNull(findGroupNode("ferry", tree))
    }

    @Test
    fun `rolls descendant counts up into the parent`() {
        val counts = buildGroupLayerCounts(layers, groups)
        assertEquals(2, counts["bus"])
        assertEquals(1, counts["rail"])
        assertEquals(3, counts["transit"])
    }

    @Test
    fun `terminates on cyclic parentage without double counting`() {
        val counts = buildGroupLayerCounts(listOf(layer("x", groupId = "a")), listOf(group("a", parentGroupId = "b"), group("b", parentGroupId = "a")))
        assertEquals(1, counts["a"])
        assertEquals(0, counts["b"])
    }

    @Test
    fun `interleaves top-level layers and groups by order, without sub-layers or nested groups`() {
        assertEquals(listOf("transit", "l-ungrouped"), mainReorderableItems(layers, groups).ids())
    }
}

/** Ported from `web/src/lib/layers/layer-archive.test.ts`. */
class LayerArchiveTest {
    private val archived = "2026-11-01T00:00:00.000Z"

    @Test
    fun `keeps everything when nothing is archived`() {
        val result = partitionArchived(listOf(layer("a"), layer("b", groupId = "g")), listOf(group("g")))
        assertEquals(listOf("a", "b"), result.layers.ids())
        assertEquals(listOf("g"), result.groups.ids())
        assertTrue(result.archived.isEmpty())
    }

    @Test
    fun `takes an archived group's nested groups and layers with it, listing only the outermost`() {
        val result = partitionArchived(
            listOf(layer("top"), layer("inner", groupId = "g", archivedAt = archived), layer("deep", groupId = "child")),
            listOf(group("g", archivedAt = archived), group("child", parentGroupId = "g")),
        )
        assertEquals(listOf("top"), result.layers.ids())
        assertTrue(result.groups.isEmpty())
        assertEquals(listOf("g"), result.archived.ids())
    }

    @Test
    fun `archives a single layer inside a live group`() {
        val result = partitionArchived(listOf(layer("kept", groupId = "g"), layer("gone", groupId = "g", archivedAt = archived)), listOf(group("g")))
        assertEquals(listOf("kept"), result.layers.ids())
        assertEquals(listOf("gone"), result.archived.ids())
    }

    @Test
    fun `survives a parent cycle`() {
        assertEquals(listOf("a", "b"), partitionArchived(emptyList(), listOf(group("a", parentGroupId = "b"), group("b", parentGroupId = "a"))).groups.ids())
    }
}

class LayerLibraryTest {
    private val templates = DefaultTemplates(
        layers = listOf(
            LayerTemplate("l:lanes", "Lanes", groupId = "g:cycling:lanes", visible = false, integrationId = "barrelman"),
            LayerTemplate("l:hillshade", "Hillshade", groupId = "g:terrain"),
            LayerTemplate("l:notes", "Notes", visible = true),
        ),
        groups = listOf(
            LayerGroupTemplate("g:cycling", "Cycling", order = 3.0),
            LayerGroupTemplate("g:cycling:lanes", "Lanes", parentGroupId = "g:cycling", integrationId = "Barrelman", basemapGroup = "cycling"),
            LayerGroupTemplate("g:terrain", "Terrain", order = 4.0, installedByDefault = false),
        ),
    )

    @Test
    fun `visibility is the override, then the user's state, then the template`() {
        val fromTemplate = buildLayerLibrary(LayerSources(templates, configuredIntegrations = setOf("barrelman")))
        assertTrue(fromTemplate.layer("l:notes")!!.visible)
        val fromState = buildLayerLibrary(LayerSources(templates, state = listOf(DefaultStateRow("l:notes", "layer", visible = false))))
        assertFalse(fromState.layer("l:notes")!!.visible)
        val fromOverride = buildLayerLibrary(
            LayerSources(templates, state = listOf(DefaultStateRow("l:notes", "layer", visible = false)), layerOverrides = mapOf("l:notes" to true)),
        )
        assertTrue(fromOverride.layer("l:notes")!!.visible)
    }

    @Test
    fun `drops what the user's integrations don't cover, comparing case-insensitively`() {
        val without = buildLayerLibrary(LayerSources(templates))
        assertNull(without.layer("l:lanes"))
        assertNull(without.group("g:cycling:lanes"))
        assertEquals(0, without.groupTotalLayerCount("g:cycling"))

        val with = buildLayerLibrary(LayerSources(templates, configuredIntegrations = setOf("BARRELMAN")))
        assertEquals(1, with.groupTotalLayerCount("g:cycling"))
    }

    @Test
    fun `leaves out store-only templates and archived items`() {
        val library = buildLayerLibrary(
            LayerSources(templates, state = listOf(DefaultStateRow("l:notes", "layer", archivedAt = "2026-11-01T00:00:00Z"))),
        )
        assertNull(library.group("g:terrain"))
        assertNull(library.layer("l:notes"))
    }

    @Test
    fun `a group switch writes the group, its descendants and their layers`() {
        val library = buildLayerLibrary(LayerSources(templates, configuredIntegrations = setOf("barrelman")))
        val change = groupVisibilityChange("g:cycling", library)
        assertEquals(setOf("g:cycling", "g:cycling:lanes"), change.groupIds)
        assertEquals(listOf("l:lanes"), change.layerIds)
    }

    @Test
    fun `a basemap group shows while a visible group draws with it`() {
        val off = buildLayerLibrary(LayerSources(templates, configuredIntegrations = setOf("barrelman")))
        assertEquals(mapOf("cycling" to false), basemapGroupVisibility(off))
        val on = buildLayerLibrary(
            LayerSources(templates, groupOverrides = mapOf("g:cycling:lanes" to true), configuredIntegrations = setOf("barrelman")),
        )
        assertEquals(mapOf("cycling" to true), basemapGroupVisibility(on))
    }

    @Test
    fun `draws only overlays under a drawable top-level group, in the API's order`() {
        val library = buildLayerLibrary(LayerSources(templates, configuredIntegrations = setOf("barrelman")))
        assertEquals("g:cycling", library.rootOf(library.layer("l:lanes")!!))
        assertEquals(listOf("l:lanes"), library.overlayLayers(drawable = setOf("g:cycling")).ids())
        assertEquals(listOf("l:lanes", "l:notes"), library.overlayLayers(drawable = setOf("g:cycling", "l:notes")).ids())
    }
}
