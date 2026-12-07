package app.parchment.lib.search

import app.parchment.lib.place.COMMON_CATEGORIES
import app.parchment.lib.place.CommonCategory
import app.parchment.lib.place.commonCategory
import app.parchment.types.CategoryResult
import app.parchment.types.AutocompleteResult
import app.parchment.lib.place.Translate
import app.parchment.types.QueryIntent
import app.parchment.router.Route
import app.parchment.types.SearchResultType

// buildSearchSuggestions from the web's services/search/search-suggestions.service.ts, as a pure function of the response.
// Recents, frequents, bookmarks and Ask come with Library and Ask.

/** The suggestion groups, in the order they show. */
enum class SuggestionGroup(val headingKey: String) {
    SuggestedCategories("palette.commands.search.groups.suggestedCategories"),
    Browse("palette.commands.search.groups.browse"),
    Brands("palette.commands.search.groups.brands"),
    Categories("palette.commands.search.groups.categories"),
    Places("palette.commands.search.groups.places"),
}

/** What a suggestion opens. */
sealed interface SuggestionTarget {
    data class Brand(val brandKey: String, val name: String) : SuggestionTarget
    data class Place(val result: AutocompleteResult) : SuggestionTarget
    data class TransitStop(val name: String, val lat: Double, val lng: Double) : SuggestionTarget
    data class Category(val id: String, val title: String?, val iconCategory: String?) : SuggestionTarget
    data class Browse(val route: Route.SearchResults) : SuggestionTarget
}

/**
 * A row or a chip. [titleKey] is a web key to translate in place of [title]; [count] fills a brand's location count.
 * [iconCategory] picks the icon's colour.
 */
data class Suggestion(
    val identity: String,
    val title: String,
    val target: SuggestionTarget,
    val icon: String,
    val iconPack: String = "lucide",
    val iconCategory: String = "default",
    val description: String? = null,
    val imageUrl: String? = null,
    val titleKey: String? = null,
    val brandCount: Int? = null,
)

data class SuggestionSection(val group: SuggestionGroup, val items: List<Suggestion>) {
    /** Categories show as chips; every other group as rows. */
    val chips: Boolean get() = group == SuggestionGroup.SuggestedCategories || group == SuggestionGroup.Categories
}

/** A raw `key=value` tag, which the server sometimes sends as a description. */
private val RAW_TAG = Regex("^\\S+=\\S+$")

/** The empty query's Categories: every common category, in its order. */
fun emptySuggestions(categories: List<CommonCategory> = COMMON_CATEGORIES): List<SuggestionSection> = listOf(
    SuggestionSection(
        SuggestionGroup.SuggestedCategories,
        categories.map {
            Suggestion(
                identity = "category:${it.id}",
                title = it.label,
                titleKey = it.labelKey,
                target = SuggestionTarget.Category(it.id, null, it.category),
                icon = it.icon,
                iconCategory = it.category,
            )
        },
    ),
)

/**
 * The Browse row for a filtered browse intent: the category, each attribute, then the hours asked for, joined by ` · `.
 * [clock] formats an `HH:mm` time.
 */
fun browseSuggestion(intent: QueryIntent?, t: Translate, clock: (String) -> String): SuggestionSection? {
    val category = intent?.category?.takeIf { intent.intent == QueryIntent.BROWSE } ?: return null
    val title = listOfNotNull(
        category.name,
        *intent.attributes.orEmpty().map { it.name }.toTypedArray(),
        t("palette.commands.search.browse.openNow", emptyMap()).takeIf { intent.openNow == true },
        intent.openUntil?.let { t("palette.commands.search.browse.openUntil", mapOf("time" to clock(it))) },
        intent.openAt?.let { t("palette.commands.search.browse.openAt", mapOf("time" to clock(it))) },
    ).joinToString(" · ")
    val route = createSearchResultsRoute(categoryId = category.id, categoryName = category.name)
        .copy(filters = intentFilters(intent).mapKeys { (id, _) -> "f.$id" })
    return SuggestionSection(
        SuggestionGroup.Browse,
        listOf(Suggestion("browse:${category.id}", title, SuggestionTarget.Browse(route), icon = "ListFilter")),
    )
}

/** A typed query's Brands, Categories and Places, each in the server's order, deduped and only when non-empty. */
fun buildSearchSuggestions(results: List<AutocompleteResult>): List<SuggestionSection> {
    val seen = mutableSetOf<String>()
    val byGroup = linkedMapOf<SuggestionGroup, MutableList<Suggestion>>()
    for (result in results) {
        val (group, suggestion) = suggestionFor(result) ?: continue
        if (!seen.add(suggestion.identity)) continue
        byGroup.getOrPut(group) { mutableListOf() }.add(suggestion)
    }
    return listOf(SuggestionGroup.Brands, SuggestionGroup.Categories, SuggestionGroup.Places)
        .mapNotNull { group -> byGroup[group]?.let { SuggestionSection(group, it) } }
}

private fun suggestionFor(result: AutocompleteResult): Pair<SuggestionGroup, Suggestion>? {
    val iconCategory = result.iconCategory ?: "default"
    return when (result.type) {
        SearchResultType.BRAND -> {
            val brand = result.brand ?: return null
            SuggestionGroup.Brands to Suggestion(
                identity = "brand:${brand.brandKey}",
                title = result.title,
                target = SuggestionTarget.Brand(brand.brandKey, brand.name),
                icon = result.icon ?: "Store",
                iconPack = result.iconPack ?: "lucide",
                imageUrl = brand.logoUrl,
                brandCount = brand.locationCount,
            )
        }
        SearchResultType.CATEGORY -> SuggestionGroup.Categories to Suggestion(
            identity = "category:${result.id}",
            title = result.title,
            target = SuggestionTarget.Category(result.id, result.title, result.iconCategory),
            icon = result.icon ?: "MapPin",
            iconPack = result.iconPack ?: "lucide",
            iconCategory = iconCategory,
        )
        SearchResultType.TRANSIT_STOP -> {
            val lat = result.lat ?: return null
            val lng = result.lng ?: return null
            SuggestionGroup.Places to Suggestion(
                identity = "place:${result.id}",
                title = result.title,
                description = result.description,
                target = SuggestionTarget.TransitStop(result.title, lat, lng),
                icon = result.icon ?: "MapPin",
                iconPack = result.iconPack ?: "lucide",
                iconCategory = iconCategory,
            )
        }
        SearchResultType.PLACE, SearchResultType.TRANSIT_ROUTE -> {
            val route = result.type == SearchResultType.TRANSIT_ROUTE
            SuggestionGroup.Places to Suggestion(
                identity = "place:${result.id}",
                title = (if (route) result.transitLine?.longName else null) ?: result.title,
                description = if (route) result.description else result.description?.takeUnless { RAW_TAG.matches(it) },
                target = SuggestionTarget.Place(result),
                icon = result.icon ?: if (route) "TrainFront" else "MapPin",
                iconPack = result.iconPack ?: "lucide",
                iconCategory = iconCategory,
            )
        }
        else -> null
    }
}

/**
 * Category results for a chip: the name from the category store, else the common category's [commonLabel], else the
 * result's own title; the colour likewise.
 */
fun categoryChipRoute(target: SuggestionTarget.Category, stored: CategoryResult?, commonLabel: String?) = createSearchResultsRoute(
    categoryId = target.id,
    categoryName = stored?.name ?: commonLabel ?: target.title,
    categoryIconCategory = stored?.iconCategory ?: commonCategory(target.id)?.category ?: target.iconCategory,
)
