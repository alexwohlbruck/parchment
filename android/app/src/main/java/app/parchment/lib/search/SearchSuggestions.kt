package app.parchment.lib.search

import app.parchment.lib.i18n.Translate
import app.parchment.lib.place.COMMON_CATEGORIES
import app.parchment.lib.place.CommonCategory
import app.parchment.lib.place.commonCategory
import app.parchment.types.CategoryResult
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import app.parchment.types.TransitLineRef
import app.parchment.types.TransitRoute
import app.parchment.types.QueryIntent
import app.parchment.router.Route
import app.parchment.types.SearchResultType
import app.parchment.lib.library.CollectionIcon
import app.parchment.lib.library.frequentChipMeta
import app.parchment.lib.place.savedPlaceId
import app.parchment.lib.recents.RECENT_SUGGESTION_LIMIT
import app.parchment.lib.recents.RecentItem
import app.parchment.types.Bookmark

// buildSearchSuggestions from the web's services/search/search-suggestions.service.ts, as a pure function of the response,
// the saved places and the recents.

/** The suggestion groups, in the order they show. */
enum class SuggestionGroup(val headingKey: String) {
    Frequents("palette.commands.search.groups.frequents"),
    SuggestedCategories("palette.commands.search.groups.suggestedCategories"),
    Browse("palette.commands.search.groups.browse"),
    Recents("palette.commands.search.groups.recents"),
    Brands("palette.commands.search.groups.brands"),
    Categories("palette.commands.search.groups.categories"),
    Places("palette.commands.search.groups.places"),
    Ask("palette.commands.search.groups.ask"),
    AskLast("palette.commands.search.groups.askLast"),
}

/** What a suggestion opens. */
sealed interface SuggestionTarget {
    data class Brand(val brandKey: String, val name: String) : SuggestionTarget
    data class Place(val result: AutocompleteResult) : SuggestionTarget

    /** A bookmark result, opened as the place it saves; [bookmark] is null when it isn't stored on this device yet. */
    data class SavedPlace(val placeId: String, val bookmark: Bookmark?) : SuggestionTarget
    data class Frequent(val bookmark: Bookmark) : SuggestionTarget
    data class Recent(val item: RecentItem) : SuggestionTarget
    data class TransitStop(val name: String, val lat: Double, val lng: Double, val feedOnestopId: String? = null, val stopId: String? = null) : SuggestionTarget
    data class Category(val id: String, val title: String?, val iconCategory: String?) : SuggestionTarget
    data class Browse(val route: Route.SearchResults) : SuggestionTarget
    data class Ask(val question: String) : SuggestionTarget
}

/**
 * A row, a chip or a tile. [titleKey] is a web key to translate in place of [title]; [brandCount] fills a brand's location
 * count. [iconCategory] picks the icon's colour, unless a saved place's [themeColor] gives it. [badges] are the
 * collections a saved place is in.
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
    val themeColor: String? = null,
    val badges: List<CollectionIcon> = emptyList(),
    /** A transit line's route, drawn as its bullet in place of the icon, curated at [bulletAt]. */
    val bullet: TransitRoute? = null,
    val bulletAt: Coordinates? = null,
)

data class SuggestionSection(val group: SuggestionGroup, val items: List<Suggestion>) {
    /** Categories show as chips; every other group as rows. */
    val chips: Boolean get() = group == SuggestionGroup.SuggestedCategories || group == SuggestionGroup.Categories
}

/** The most frequents the empty query shows. */
const val FREQUENT_SUGGESTION_LIMIT = 8

/** A raw `key=value` tag, which the server sometimes sends as a description. */
private val RAW_TAG = Regex("^\\S+=\\S+$")

/**
 * The empty query: up to 8 frequents as tiles, every common category in its order, then up to 8 [recents] (newest first)
 * with [placeBadges] on saved places.
 */
fun emptySuggestions(
    frequents: List<Bookmark> = emptyList(),
    recents: List<RecentItem> = emptyList(),
    placeBadges: Map<String, List<CollectionIcon>> = emptyMap(),
    categories: List<CommonCategory> = COMMON_CATEGORIES,
): List<SuggestionSection> = listOfNotNull(
    frequentsSection(frequents),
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
    recentsSection(recents, placeBadges),
)

private fun frequentsSection(bookmarks: List<Bookmark>): SuggestionSection? {
    val tiles = bookmarks.filter { !it.frequentType.isNullOrEmpty() && savedPlaceId(it.externalIds) != null }.take(FREQUENT_SUGGESTION_LIMIT)
    if (tiles.isEmpty()) return null
    return SuggestionSection(
        SuggestionGroup.Frequents,
        tiles.map { bookmark ->
            val chip = frequentChipMeta(bookmark)
            Suggestion(
                identity = "frequent:${bookmark.id}",
                title = chip.title ?: bookmark.name,
                titleKey = chip.labelKey,
                description = bookmark.address?.takeIf { it.isNotEmpty() },
                target = SuggestionTarget.Frequent(bookmark),
                icon = chip.icon,
                iconPack = chip.iconPack,
                themeColor = chip.color,
            )
        },
    )
}

private fun recentsSection(recents: List<RecentItem>, placeBadges: Map<String, List<CollectionIcon>>): SuggestionSection? {
    if (recents.isEmpty()) return null
    return SuggestionSection(
        SuggestionGroup.Recents,
        recents.take(RECENT_SUGGESTION_LIMIT).map { item ->
            val (title, badges) = when (item) {
                is RecentItem.PlaceItem -> item.entry.title to placeBadges[item.entry.id].orEmpty()
                is RecentItem.SearchItem -> item.entry.query to emptyList()
            }
            Suggestion(item.identity, title, SuggestionTarget.Recent(item), icon = "History", badges = badges)
        },
    )
}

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

/**
 * [sections] with the Ask row for [query] (`SEARCH_GROUP_ORDER`): after Browse when the query [asksFirst] (its intent is
 * `ask` and Press Enter to ask is on), else after everything.
 */
fun withAskRow(sections: List<SuggestionSection>, query: String, asksFirst: Boolean): List<SuggestionSection> {
    val row = Suggestion("ask:$query", query, SuggestionTarget.Ask(query), icon = "MessageCircleQuestion")
    if (!asksFirst) return sections + SuggestionSection(SuggestionGroup.AskLast, listOf(row))
    val browse = sections.takeWhile { it.group == SuggestionGroup.Browse }
    return browse + SuggestionSection(SuggestionGroup.Ask, listOf(row)) + sections.drop(browse.size)
}

/**
 * A typed query's matching [recents] (up to 8), then its Brands, Categories and Places, each in the server's order, deduped
 * and only when non-empty. A live result for an entity a shown recent stands for is dropped. A bookmark result stands for
 * the place it saves, in its saved look ([bookmark] looks it up by id), and a plain hit for that place is dropped.
 */
fun buildSearchSuggestions(
    results: List<AutocompleteResult>,
    recents: List<RecentItem> = emptyList(),
    bookmark: (String) -> Bookmark? = { null },
    placeBadges: Map<String, List<CollectionIcon>> = emptyMap(),
): List<SuggestionSection> {
    val recentSection = recentsSection(recents, placeBadges)
    val seen = recentSection?.items.orEmpty().mapTo(mutableSetOf()) { it.identity }
    val mapped = results.mapNotNull { suggestionFor(it, bookmark, placeBadges) }
    val saved = mapped.filter { (_, it) -> it.target is SuggestionTarget.SavedPlace }.mapTo(mutableSetOf()) { (_, it) -> it.identity }
    val byGroup = linkedMapOf<SuggestionGroup, MutableList<Suggestion>>()
    for ((group, suggestion) in mapped) {
        if (suggestion.target !is SuggestionTarget.SavedPlace && suggestion.identity in saved) continue
        if (!seen.add(suggestion.identity)) continue
        byGroup.getOrPut(group) { mutableListOf() }.add(suggestion)
    }
    return listOfNotNull(recentSection) + listOf(SuggestionGroup.Brands, SuggestionGroup.Categories, SuggestionGroup.Places)
        .mapNotNull { group -> byGroup[group]?.let { SuggestionSection(group, it) } }
}

private fun suggestionFor(
    result: AutocompleteResult,
    bookmarkById: (String) -> Bookmark?,
    placeBadges: Map<String, List<CollectionIcon>>,
): Pair<SuggestionGroup, Suggestion>? {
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
                target = SuggestionTarget.TransitStop(result.title, lat, lng, result.transitStopRef?.feedOnestopId, result.transitStopRef?.stopId),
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
                badges = if (route) emptyList() else placeBadges[result.id].orEmpty(),
                bullet = if (route) result.transitLine?.toRoute(result.id) else null,
                bulletAt = if (route) result.lat?.let { lat -> result.lng?.let { Coordinates(lat, it) } } else null,
            )
        }
        SearchResultType.BOOKMARK -> {
            val bookmark = bookmarkById(result.id)
            val placeId = bookmark?.let { savedPlaceId(it.externalIds) } ?: result.id
            val chip = bookmark?.let(::frequentChipMeta)
            SuggestionGroup.Places to Suggestion(
                identity = "place:$placeId",
                title = result.title,
                description = if (bookmark != null && bookmark.frequentType.isNullOrEmpty()) bookmark.address?.takeIf { it.isNotEmpty() } else result.description,
                target = SuggestionTarget.SavedPlace(placeId, bookmark),
                icon = chip?.icon ?: result.icon ?: "Bookmark",
                iconPack = chip?.iconPack ?: result.iconPack ?: "lucide",
                themeColor = chip?.color,
                badges = placeBadges[placeId].orEmpty(),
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

/** A line as its bullet draws it; a search hit without a short name keeps its icon, as on the web. */
fun TransitLineRef.toRoute(resultId: String): TransitRoute? {
    val label = shortName?.ifEmpty { null } ?: return null
    return TransitRoute(routeId ?: resultId.substringAfterLast(':'), label, longName, color, textColor, routeType)
}
