package app.parchment.lib.integrations

import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.layers.IntegrationCapability
import app.parchment.types.IntegrationDefinition
import app.parchment.types.IntegrationScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationCatalogTest {
    private fun definition(id: String, scope: List<IntegrationScope> = listOf(IntegrationScope.SYSTEM), capabilities: List<String> = listOf("search"),
                           paid: Boolean = false, schemes: List<String>? = null) =
        IntegrationDefinition(id, id.replaceFirstChar { it.uppercase() }, paid = paid, cloud = false, scope = scope, capabilities = capabilities, configSchema = "apiKeySchema", supportedSchemes = schemes)

    private fun record(integrationId: String, user: String? = null, active: Boolean = true, updated: String? = null) =
        ConfiguredIntegration(integrationId, capabilities = listOf(IntegrationCapability("search", active)), id = "r-$integrationId-$user", userId = user, updatedAt = updated)

    private fun ids(filters: IntegrationFilters, entries: List<IntegrationEntry>) = IntegrationCatalog.apply(filters, entries) { "" }.map { it.integration.id }

    @Test
    fun `each scope gets an entry until configured there`() {
        val entries = IntegrationCatalog.entries(listOf(definition("openrouter", listOf(IntegrationScope.USER, IntegrationScope.SYSTEM))), listOf(record("openrouter", user = "u1")))
        assertEquals(listOf(IntegrationScope.USER, IntegrationScope.SYSTEM), entries.map { it.scope })
        assertNotNull(entries[0].record)
        assertNull(entries[1].record)
    }

    @Test
    fun `status follows the record and its capabilities`() {
        val google = definition("google")
        assertEquals(IntegrationStatus.NotConnected, IntegrationCatalog.status(IntegrationEntry(google, IntegrationScope.SYSTEM, null), emptySet()))
        assertEquals(IntegrationStatus.Disabled, IntegrationCatalog.status(IntegrationEntry(google, IntegrationScope.SYSTEM, record("google", active = false)), emptySet()))
        val on = IntegrationEntry(google, IntegrationScope.SYSTEM, record("google"))
        assertEquals(IntegrationStatus.Degraded, IntegrationCatalog.status(on, setOf("google")))
        assertEquals(IntegrationStatus.Connected, IntegrationCatalog.status(on, emptySet()))
    }

    @Test
    fun `filters combine and hold one value per group`() {
        val entries = IntegrationCatalog.entries(
            listOf(definition("alpha", paid = true), definition("beta", capabilities = listOf("routing")), definition("gamma", schemes = listOf("user-e2ee"))),
            listOf(record("beta")),
        )
        var filters = IntegrationFilters().toggle(IntegrationFilters.Group.Cost, "free").toggle(IntegrationFilters.Group.Cost, "paid")
        assertEquals("paid", filters.single[IntegrationFilters.Group.Cost])
        assertEquals(listOf("alpha"), ids(filters, entries))
        filters = filters.toggle(IntegrationFilters.Group.Cost, "paid")
        assertNull(filters.single[IntegrationFilters.Group.Cost])
        assertEquals(listOf("beta"), ids(filters.toggle(IntegrationFilters.Group.Status, "connected"), entries))
        assertEquals(listOf("gamma"), ids(IntegrationFilters().toggle(IntegrationFilters.Group.Encryption, "e2ee"), entries))
        val both = IntegrationFilters().toggleCapability("routing").toggleCapability("search")
        assertTrue(ids(both, entries).isEmpty())
        assertEquals(2, both.count)
        assertFalse(both.cleared().isActive)
    }

    @Test
    fun `search matches every word ignoring accents`() {
        val entries = IntegrationCatalog.entries(listOf(definition("dawarich"), definition("mapbox")), emptyList())
        val found = IntegrationCatalog.apply(IntegrationFilters(query = "DAWÁ history"), entries) { if (it.id == "dawarich") "Private location history" else "" }
        assertEquals(listOf("dawarich"), found.map { it.integration.id })
    }

    @Test
    fun `sorts by name or date and flips on a second pick`() {
        val entries = IntegrationCatalog.entries(
            listOf(definition("charlie"), definition("alpha"), definition("bravo")),
            listOf(record("charlie", updated = "2026-12-09T00:00:00Z"), record("alpha", updated = "2026-12-01T00:00:00Z")),
        )
        var filters = IntegrationFilters()
        assertEquals(listOf("alpha", "bravo", "charlie"), ids(filters, entries))
        filters = filters.pickSort(IntegrationFilters.SortField.Alphabetical)
        assertFalse(filters.ascending)
        assertEquals(listOf("charlie", "bravo", "alpha"), ids(filters, entries))
        filters = filters.pickSort(IntegrationFilters.SortField.DateModified)
        assertEquals(listOf("charlie", "alpha", "bravo"), ids(filters, entries))
        assertEquals(listOf("charlie", "alpha", "bravo"), ids(filters.pickSort(IntegrationFilters.SortField.Popularity), entries))
    }
}
