package app.parchment.lib.search

import app.parchment.lib.place.Translate
import app.parchment.lib.place.getOsmTagLabel
import app.parchment.types.CategoryFieldDefinition
import app.parchment.types.Coordinates
import app.parchment.types.Place
import java.time.Instant
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/search/search-filters.ts and the filter and sort parts of stores/search.store.ts.
// A filter's value is a list of strings: a toggle on is ["1"], a select its one value, a multi-select every chosen value,
// and empty is the default.

enum class FilterType { Toggle, Select, MultiSelect, Custom }

data class FilterOption(val label: String, val value: String)

/** What a filter narrows a category search to on the server: `filter` entries and tag matches. */
data class ServerFilter(val filter: Map<String, JsonElement> = emptyMap(), val tags: Map<String, String> = emptyMap())

class FilterDef(
    val id: String,
    val type: FilterType,
    val label: String,
    val options: List<FilterOption> = emptyList(),
    val match: (Place, List<String>) -> Boolean,
    val toServerFilter: ((List<String>) -> ServerFilter?)? = null,
)

const val HOURS_FILTER_ID = "hours"
const val FILTER_ON = "1"

private val ACCESS_VALUES = listOf("private", "permissive", "customers", "permit", "destination")

fun filterDefinitions(t: Translate, now: () -> Instant = Instant::now): List<FilterDef> = listOf(
    FilterDef(
        id = HOURS_FILTER_ID,
        type = FilterType.Custom,
        label = t("search.hours.label", emptyMap()),
        match = { place, value ->
            val filter = parseHoursFilter(value.firstOrNull())
            filter == null || matchesHoursFilter(place.openingHours?.value, filter, place.timezone, now()) != false
        },
        toServerFilter = { value -> if (parseHoursFilter(value.firstOrNull()) != null) ServerFilter(mapOf("hasHours" to JsonPrimitive(true))) else null },
    ),
    FilterDef(
        id = "access",
        type = FilterType.MultiSelect,
        label = t("place.osmTags.labels.access", emptyMap()),
        options = listOf(FilterOption(t("search.filters.access.public", emptyMap()), "yes")) +
            ACCESS_VALUES.map { FilterOption(t("search.filters.access.$it", emptyMap()), it) },
        match = { place, selected -> selected.isEmpty() || (place.tags?.get("access") ?: "") in selected },
        toServerFilter = { selected -> if (selected.isEmpty()) null else ServerFilter(mapOf("access" to JsonArray(selected.map(::JsonPrimitive)))) },
    ),
    FilterDef(
        id = "fee",
        type = FilterType.Select,
        label = t("place.osmTags.labels.fee", emptyMap()),
        options = listOf(FilterOption(t("search.filters.fee.free", emptyMap()), "free"), FilterOption(t("search.filters.fee.paid", emptyMap()), "paid")),
        match = { place, value ->
            when (value.firstOrNull()) {
                "free" -> place.tags?.get("fee") == "no"
                "paid" -> place.tags?.get("fee") == "yes"
                else -> true
            }
        },
        toServerFilter = { value ->
            value.firstOrNull()?.let { ServerFilter(mapOf("fee" to JsonPrimitive(if (it == "free") "no" else "yes"))) }
        },
    ),
)

private val HARDCODED_TAG_KEYS = setOf("access", "fee")
private val FILTERABLE_FIELD_TYPES = setOf("check", "combo", "semiCombo", "radio")

/** The server's `isFilterableField`: a check, or a combo, semi-combo or radio with options. */
fun isFilterableField(field: CategoryFieldDefinition): Boolean =
    field.type in FILTERABLE_FIELD_TYPES && (field.type == "check" || field.options != null)

/** A filter per filterable field of the category's preset, skipping Access, Fee and repeated keys. */
fun generateFiltersFromFields(fields: List<CategoryFieldDefinition>): List<FilterDef> {
    val seen = mutableSetOf<String>()
    return fields
        .filter { isFilterableField(it) && it.key !in HARDCODED_TAG_KEYS && seen.add(it.key) }
        .map { field ->
            val key = field.key
            when (field.type) {
                "check" -> FilterDef(
                    id = "tag:$key",
                    type = FilterType.Toggle,
                    label = field.label?.takeIf { it.isNotEmpty() } ?: getOsmTagLabel(key),
                    match = { place, value -> value.isEmpty() || place.tags?.get(key) == "yes" },
                    toServerFilter = { value -> if (value.isEmpty()) null else ServerFilter(tags = mapOf(key to "yes")) },
                )
                "semiCombo" -> FilterDef(
                    id = "tag:$key",
                    type = FilterType.MultiSelect,
                    label = getOsmTagLabel(key),
                    options = comboOptions(field),
                    match = { place, selected ->
                        if (selected.isEmpty()) {
                            true
                        } else {
                            val values = place.tags?.get(key)?.split(';')?.map { it.trim() }.orEmpty()
                            selected.any { it in values }
                        }
                    },
                )
                else -> FilterDef(
                    id = "tag:$key",
                    type = FilterType.Select,
                    label = getOsmTagLabel(key),
                    options = comboOptions(field),
                    match = { place, value -> value.isEmpty() || place.tags?.get(key) == value.first() },
                    toServerFilter = { value -> value.firstOrNull()?.let { ServerFilter(tags = mapOf(key to it)) } },
                )
            }
        }
}

private fun comboOptions(field: CategoryFieldDefinition): List<FilterOption> = field.options.orEmpty().map { (value, label) ->
    val text = when (label) {
        is JsonPrimitive -> label.content.takeIf { label.isString }
        is JsonObject -> (label["title"] as? JsonPrimitive)?.content
        else -> null
    }
    FilterOption(text?.takeIf { it.isNotEmpty() } ?: titleCase(value), value)
}

private fun titleCase(value: String) =
    value.replace('_', ' ').split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }

/** Where distances are measured from. */
data class SortContext(val origin: Coordinates)

class SortDef(
    val id: String,
    val label: String,
    val serverValue: String?,
    val isAvailable: (List<Place>) -> Boolean,
    val compare: (Place, Place, SortContext) -> Int,
)

const val DEFAULT_SORT = "relevance"

fun sortDefinitions(t: Translate): List<SortDef> = listOf(
    SortDef(DEFAULT_SORT, t("search.sort.relevance", emptyMap()), "relevance", { true }, { _, _, _ -> 0 }),
    SortDef("distance", t("search.sort.distance", emptyMap()), "distance", { true }) { a, b, ctx ->
        distanceKm(ctx.origin, a).compareTo(distanceKm(ctx.origin, b))
    },
    SortDef("rating", t("search.sort.rating", emptyMap()), null, { places -> places.any { it.ratings?.rating?.value != null } }) { a, b, _ ->
        (b.ratings?.rating?.value ?: -1.0).compareTo(a.ratings?.rating?.value ?: -1.0)
    },
)

/** Great-circle distance from [origin] to the place's centre (turf's haversine), treating a place without one as at 0,0. */
private fun distanceKm(origin: Coordinates, place: Place): Double {
    val to = place.geometry?.value?.center ?: Coordinates(0.0, 0.0)
    val dLat = Math.toRadians(to.lat - origin.lat)
    val dLng = Math.toRadians(to.lng - origin.lng)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(origin.lat)) * cos(Math.toRadians(to.lat)) * sin(dLng / 2).pow(2)
    return 2 * 6371.0088 * asin(sqrt(a))
}

/** Every filter value set away from its default, so the rest match everything. */
typealias FilterValues = Map<String, List<String>>

/**
 * `filteredSearchResults`: the results every filter matches, sorted unless by Best match, then with an hours filter the ones whose
 * hours match ahead of those with none to check.
 */
fun filterResults(
    results: List<Place>,
    defs: List<FilterDef>,
    filters: FilterValues,
    sort: SortDef?,
    context: SortContext,
    now: Instant = Instant.now(),
): List<Place> {
    var kept = results.filter { place -> defs.all { it.match(place, filters[it.id].orEmpty()) } }
    if (sort != null && sort.id != DEFAULT_SORT) kept = kept.sortedWith { a, b -> sort.compare(a, b, context) }
    val hours = parseHoursFilter(filters[HOURS_FILTER_ID]?.firstOrNull()) ?: return kept
    val (listed, unlisted) = kept.partition { matchesHoursFilter(it.openingHours?.value, hours, it.timezone, now) == true }
    return listed + unlisted
}

/** Where results without hours begin while filtering by hours, else null. */
fun unlistedHoursStart(filtered: List<Place>, filters: FilterValues, now: Instant = Instant.now()): Int? {
    val hours = parseHoursFilter(filters[HOURS_FILTER_ID]?.firstOrNull()) ?: return null
    return filtered.indexOfFirst { matchesHoursFilter(it.openingHours?.value, hours, it.timezone, now) == null }.takeIf { it >= 0 }
}

data class HoursPreview(val matches: Int, val unlisted: Int)

/** What the hours filter [value] would leave of [results] with the other filters applied. */
fun previewHoursFilter(results: List<Place>, defs: List<FilterDef>, filters: FilterValues, value: String, now: Instant = Instant.now()): HoursPreview {
    val hours = parseHoursFilter(value) ?: return HoursPreview(0, 0)
    val others = defs.filter { it.id != HOURS_FILTER_ID }
    var matches = 0
    var unlisted = 0
    for (place in results) {
        if (!others.all { it.match(place, filters[it.id].orEmpty()) }) continue
        when (matchesHoursFilter(place.openingHours?.value, hours, place.timezone, now)) {
            true -> matches++
            null -> unlisted++
            false -> Unit
        }
    }
    return HoursPreview(matches, unlisted)
}

/** `serverFilterParams`: what a category search sends for the current filters and sort, each only when set. */
fun serverFilterParams(defs: List<FilterDef>, filters: FilterValues, sort: SortDef?): Triple<String?, Map<String, JsonElement>?, Map<String, String>?> {
    val filter = mutableMapOf<String, JsonElement>()
    val tags = mutableMapOf<String, String>()
    for (def in defs) {
        val server = def.toServerFilter?.invoke(filters[def.id].orEmpty()) ?: continue
        filter += server.filter
        tags += server.tags
    }
    return Triple(sort?.serverValue, filter.ifEmpty { null }, tags.ifEmpty { null })
}
