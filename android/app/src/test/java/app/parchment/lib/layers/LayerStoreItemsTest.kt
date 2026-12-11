package app.parchment.lib.layers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's `buildLayerStoreItems` cases from layer-templates.test.ts. */
class LayerStoreItemsTest {
    private val groups = listOf(
        LayerGroupTemplate("g:transit", "Transit", order = 2.0),
        LayerGroupTemplate("g:terrain", "Terrain", order = 4.0, installedByDefault = false),
        LayerGroupTemplate("g:terrain:contours", "Contours", order = 0.0, parentGroupId = "g:terrain"),
        LayerGroupTemplate("g:loom", "Loom", order = 3.0, integrationId = "loom"),
    )
    private val layers = listOf(
        LayerTemplate("l:rail", "Rail", order = 0.0, groupId = "g:transit"),
        LayerTemplate("l:hillshade", "Hillshade", order = 1.0, groupId = "g:terrain"),
        LayerTemplate("l:contour-lines", "Contour lines", order = 2.0, groupId = "g:terrain:contours"),
        LayerTemplate("l:traffic", "Traffic", order = 10.0),
        LayerTemplate("l:notes", "OSM Notes", order = 14.0, installedByDefault = false),
        LayerTemplate("l:aqi", "AQI", order = 5.0, groupId = "g:terrain", isSubLayer = true),
    )

    private fun build(rows: List<DefaultStateRow> = emptyList(), available: (String?) -> Boolean = { true }): List<LayerStoreItem> {
        val index = rows.associateBy { it.templateId }
        return buildLayerStoreItems(groups, layers, { index[it] }, { index[it] }, available)
    }

    @Test
    fun listsEveryBundleRootNotAddedFirstThenByOrder() {
        assertEquals(listOf("g:terrain", "l:notes", "g:transit", "g:loom", "l:traffic"), build().map { it.templateId })
    }

    @Test
    fun carriesNestedLayersNamingOnlySubgroups() {
        val terrain = build().first { it.templateId == "g:terrain" }
        assertEquals(listOf("l:hillshade", "l:contour-lines", "l:aqi"), terrain.layers.map { it.templateId })
        assertNull(terrain.layers.first { it.templateId == "l:hillshade" }.groupName)
        assertEquals("Contours", terrain.layers.first { it.templateId == "l:contour-lines" }.groupName)
    }

    @Test
    fun aStandaloneLayerBundleContainsItself() {
        assertEquals(listOf(LayerStoreItemLayer("l:notes", "OSM Notes", null)), build().first { it.templateId == "l:notes" }.layers)
    }

    @Test
    fun omitsBundlesWhoseIntegrationIsMissing() {
        assertFalse(build(available = { it != "loom" }).any { it.templateId == "g:loom" })
    }

    @Test
    fun addingTheRootAddsTheBundle() {
        val added = build(listOf(DefaultStateRow("g:terrain", "group", hidden = false)))
        assertTrue(added.first { it.templateId == "g:terrain" }.added)
        assertEquals(listOf("l:notes", "g:transit", "g:loom", "g:terrain", "l:traffic"), added.map { it.templateId })
    }

    @Test
    fun subtreesSurviveAReparentedCycle() {
        val index = mapOf(
            "g:transit" to DefaultStateRow("g:transit", "group", parentGroupId = "g:terrain"),
            "g:terrain" to DefaultStateRow("g:terrain", "group", parentGroupId = "g:transit"),
        )
        assertEquals(listOf("g:terrain", "g:transit", "g:terrain:contours"), collectGroupSubtree("g:terrain", groups, { index[it] }))
        assertEquals(listOf("l:rail", "l:hillshade", "l:contour-lines", "l:aqi"), collectGroupLayerTemplateIds(listOf("g:transit", "g:terrain", "g:terrain:contours"), layers) { null })
    }
}
