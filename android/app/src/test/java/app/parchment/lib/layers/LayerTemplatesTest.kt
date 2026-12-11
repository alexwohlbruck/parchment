package app.parchment.lib.layers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ported from `web/src/lib/layers/layer-templates.test.ts`. */
private fun state(templateId: String = "x", type: String = "group", hidden: Boolean? = null, groupId: String? = null, parentGroupId: String? = null, order: Double? = null) =
    DefaultStateRow(templateId, type, hidden = hidden, groupId = groupId, parentGroupId = parentGroupId, order = order)

private fun lookup(vararg rows: DefaultStateRow): StateLookup {
    val byId = rows.associateBy { it.templateId }
    return { byId[it] }
}

private val none: StateLookup = { null }

private val GROUPS = listOf(
    LayerGroupTemplate("g:transit", "Transit", order = 2.0),
    LayerGroupTemplate("g:terrain", "Terrain", order = 4.0, installedByDefault = false),
    LayerGroupTemplate("g:terrain:contours", "Contours", order = 0.0, parentGroupId = "g:terrain"),
    LayerGroupTemplate("g:loom", "Loom", order = 3.0, integrationId = "loom"),
)

private val LAYERS = listOf(
    LayerTemplate("l:rail", "Rail", order = 0.0, groupId = "g:transit"),
    LayerTemplate("l:hillshade", "Hillshade", order = 1.0, groupId = "g:terrain"),
    LayerTemplate("l:contour-lines", "Contour lines", order = 2.0, groupId = "g:terrain:contours"),
    LayerTemplate("l:traffic", "Traffic", order = 10.0),
    LayerTemplate("l:notes", "OSM Notes", order = 14.0, installedByDefault = false),
    LayerTemplate("l:aqi", "AQI", order = 5.0, groupId = "g:terrain", isSubLayer = true),
)

class IsTemplateAddedTest {
    private val optIn = LayerGroupTemplate("g:terrain", "Terrain", installedByDefault = false)
    private val shipped = LayerGroupTemplate("g:transit", "Transit")

    @Test
    fun `a template with no state row follows installedByDefault`() {
        assertTrue(isTemplateAdded(shipped, null))
        assertFalse(isTemplateAdded(optIn, null))
    }

    @Test
    fun `a null hidden is not a decision`() {
        assertFalse(isTemplateAdded(optIn, state(hidden = null, order = 3.0)))
    }

    @Test
    fun `hidden true removes a shipped template and false adds a store-only one`() {
        assertFalse(isTemplateAdded(shipped, state(hidden = true)))
        assertTrue(isTemplateAdded(optIn, state(hidden = false)))
    }
}

class ResolveAddedGroupIdsTest {
    @Test
    fun `ships the default groups and withholds the store-only ones with their subgroups`() {
        val added = resolveAddedGroupIds(GROUPS, none)
        assertTrue("g:transit" in added)
        assertFalse("g:terrain" in added)
        assertFalse("g:terrain:contours" in added)
    }

    @Test
    fun `adding the root brings its subgroups along`() {
        val added = resolveAddedGroupIds(GROUPS, lookup(state("g:terrain", hidden = false)))
        assertTrue("g:terrain" in added)
        assertTrue("g:terrain:contours" in added)
    }

    @Test
    fun `removing a root removes a subgroup the user had explicitly added`() {
        val added = resolveAddedGroupIds(GROUPS, lookup(state("g:terrain", hidden = true), state("g:terrain:contours", hidden = false)))
        assertFalse("g:terrain:contours" in added)
    }

    @Test
    fun `a group re-parented under a removed group goes with its new parent`() {
        val added = resolveAddedGroupIds(
            GROUPS,
            lookup(state("g:transit", hidden = true), state("g:terrain", hidden = false), state("g:terrain:contours", parentGroupId = "g:transit")),
        )
        assertFalse("g:terrain:contours" in added)
    }

    @Test
    fun `a cyclic parent chain resolves to removed rather than hanging`() {
        val cyclic = listOf(LayerGroupTemplate("a", "A", parentGroupId = "b"), LayerGroupTemplate("b", "B", parentGroupId = "a"))
        assertEquals(0, resolveAddedGroupIds(cyclic, none).size)
    }
}

class IsLayerTemplateAddedTest {
    private val groupIds = GROUPS.map { it.templateId }.toSet()

    private fun added(vararg rows: DefaultStateRow): (String) -> Boolean {
        val get = lookup(*rows)
        val addedGroups = resolveAddedGroupIds(GROUPS, get)
        return { id -> isLayerTemplateAdded(LAYERS.first { it.templateId == id }, get, addedGroups, groupIds) }
    }

    @Test
    fun `a layer follows its group's membership`() {
        assertTrue(added()("l:rail"))
        assertFalse(added()("l:hillshade"))
        assertTrue(added(state("g:terrain", hidden = false))("l:hillshade"))
    }

    @Test
    fun `a layer the user deleted stays out when the group comes back`() {
        assertFalse(added(state("g:terrain", hidden = false), state("l:hillshade", "layer", hidden = true))("l:hillshade"))
    }

    @Test
    fun `an ungrouped store-only layer follows only its own state`() {
        assertFalse(added()("l:notes"))
        assertTrue(added(state("l:notes", "layer", hidden = false))("l:notes"))
    }

    @Test
    fun `a layer moved into a user-owned group is not cascaded on`() {
        assertTrue(added(state("l:hillshade", "layer", groupId = "user-group-1"))("l:hillshade"))
    }
}
