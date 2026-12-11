package app.parchment.lib.integrations

import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.types.IntegrationDefinition
import app.parchment.types.IntegrationScope
import java.text.Normalizer

/** One row of the catalog: a stored record at its scope, or a scope the integration still offers unconfigured. */
data class IntegrationEntry(val integration: IntegrationDefinition, val scope: IntegrationScope, val record: ConfiguredIntegration?) {
    val key: String get() = record?.id ?: "${integration.id}:${scope.name}"
}

enum class IntegrationStatus { NotConnected, Disabled, Degraded, Connected }

/** The catalog's filters, as `useIntegrationFilters.ts`. Capabilities combine; every other group holds one value. */
data class IntegrationFilters(
    val query: String = "",
    val capabilities: List<String> = emptyList(),
    val single: Map<Group, String> = emptyMap(),
    val sort: SortField = SortField.Alphabetical,
    val ascending: Boolean = true,
) {
    enum class Group(val key: String, val options: List<String>) {
        Cost("cost", listOf("free", "paid")),
        Hosting("hosting", listOf("cloud", "selfHosted")),
        Status("status", listOf("connected", "notConnected")),
        Encryption("encryption", listOf("server", "e2ee")),
    }

    enum class SortField(val key: String) { Popularity("popularity"), Alphabetical("alphabetical"), DateModified("dateModified") }

    /** Picking the selected value clears the group; another value replaces it. */
    fun toggle(group: Group, value: String) = copy(single = if (single[group] == value) single - group else single + (group to value))

    fun toggleCapability(id: String) = copy(capabilities = if (id in capabilities) capabilities - id else capabilities + id)

    /** A second pick of the current field flips the direction. */
    fun pickSort(field: SortField) = if (sort == field) copy(ascending = !ascending) else copy(sort = field, ascending = true)

    fun cleared() = copy(capabilities = emptyList(), single = emptyMap())

    val count: Int get() = capabilities.size + single.size
    val isActive: Boolean get() = count > 0 || query.isNotBlank()
}

object IntegrationCatalog {
    /** `allIntegrations`: one entry per record, plus one per scope still open, in the server's order. */
    fun entries(definitions: List<IntegrationDefinition>, records: List<ConfiguredIntegration>): List<IntegrationEntry> =
        definitions.flatMap { integration ->
            val configured = records.filter { it.integrationId == integration.id }.map { IntegrationEntry(integration, scopeOf(it, integration), it) }
            val open = integration.scope.filter { scope -> configured.none { it.scope == scope } }.map { IntegrationEntry(integration, it, null) }
            configured + open
        }

    /** `recordScope`: only an integration offered at both scopes needs the record to say. */
    fun scopeOf(record: ConfiguredIntegration, integration: IntegrationDefinition): IntegrationScope =
        integration.scope.singleOrNull() ?: if (record.userId == null) IntegrationScope.SYSTEM else IntegrationScope.USER

    /** The capabilities offered among [entries], sorted by their label. */
    fun capabilities(entries: List<IntegrationEntry>, label: (String) -> String): List<String> =
        entries.flatMap { it.integration.capabilities }.distinct().sortedBy(label)

    fun status(entry: IntegrationEntry, degraded: Set<String>): IntegrationStatus {
        val record = entry.record ?: return IntegrationStatus.NotConnected
        val caps = entry.integration.capabilities
        if (caps.isNotEmpty() && caps.none(record::isActive)) return IntegrationStatus.Disabled
        return if (entry.integration.id in degraded) IntegrationStatus.Degraded else IntegrationStatus.Connected
    }

    fun apply(filters: IntegrationFilters, entries: List<IntegrationEntry>, describe: (IntegrationDefinition) -> String): List<IntegrationEntry> {
        val single = filters.single
        val items = entries.filter { entry ->
            val integration = entry.integration
            val schemes = integration.supportedSchemes ?: listOf("server-key")
            filters.capabilities.all { it in integration.capabilities } &&
                single[IntegrationFilters.Group.Cost]?.let { (it == "paid") == (integration.paid == true) } ?: true &&
                single[IntegrationFilters.Group.Hosting]?.let { (it == "cloud") == (integration.cloud == true) } ?: true &&
                single[IntegrationFilters.Group.Status]?.let { (it == "connected") == (entry.record != null) } ?: true &&
                single[IntegrationFilters.Group.Encryption]?.let { (if (it == "e2ee") "user-e2ee" else "server-key") in schemes } ?: true &&
                matches(filters.query, integration.name + " " + describe(integration))
        }
        val sorted = when (filters.sort) {
            IntegrationFilters.SortField.Alphabetical -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.integration.name })
            IntegrationFilters.SortField.DateModified -> items.sortedByDescending { it.record?.updatedAt.orEmpty() }
            IntegrationFilters.SortField.Popularity -> items
        }
        return if (filters.ascending) sorted else sorted.reversed()
    }

    /** Every word of the query in the text, ignoring case and accents. */
    fun matches(query: String, text: String): Boolean {
        val haystack = fold(text)
        return fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }.all { it in haystack }
    }

    private fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
}
