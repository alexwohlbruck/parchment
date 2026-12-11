package app.parchment.lib.recents

import app.parchment.lib.place.formatAddress
import app.parchment.types.Place
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.util.Locale

// The web's lib/recents/recent-entries.ts. Each entry keeps the blob's fields it doesn't know in [extra],
// so rewriting a blob another client wrote never drops them.

object RecentSearchKind {
    const val TEXT = "text"
    const val CATEGORY = "category"
    const val BRAND = "brand"
    const val ASK = "ask"
}

/** A committed search: typed text, a POI category, a brand or an Ask question. [at] is epoch ms. */
@Serializable
data class RecentSearchEntry(
    val query: String,
    val at: Long,
    val kind: String? = null,
    val threadId: String? = null,
    val categoryId: String? = null,
    val brandKey: String? = null,
    val brandName: String? = null,
    val brandLogoUrl: String? = null,
    val iconName: String? = null,
    val iconPack: String? = null,
    val iconCategory: String? = null,
    @Transient val extra: JsonObject = EMPTY,
)

@Serializable
data class RouteBulletStyle(val label: String, val color: String? = null, val textColor: String? = null)

/** A recently viewed place, just enough to draw a row and rebuild its route. [id] is the `Place.id`; [at] is epoch ms. */
@Serializable
data class RecentPlaceEntry(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: String? = null,
    val iconPack: String? = null,
    val category: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val bullet: RouteBulletStyle? = null,
    val at: Long,
    @Transient val extra: JsonObject = EMPTY,
)

private val EMPTY = JsonObject(emptyMap())

private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = true }

private fun <T> decodeKeeping(serializer: KSerializer<T>, obj: JsonObject, keep: (T, JsonObject) -> T): T? =
    runCatching { keep(json.decodeFromJsonElement(serializer, obj), obj) }.getOrNull()

private fun <T> encodeKeeping(serializer: KSerializer<T>, value: T, extra: JsonObject): JsonObject {
    val known = (0 until serializer.descriptor.elementsCount).map(serializer.descriptor::getElementName).toSet()
    return JsonObject(extra.filterKeys { it !in known } + json.encodeToJsonElement(serializer, value).jsonObject)
}

/** Null for a stored item that isn't a recent search. */
fun decodeRecentSearch(obj: JsonObject): RecentSearchEntry? =
    decodeKeeping(RecentSearchEntry.serializer(), obj) { entry, raw -> entry.copy(extra = raw) }

fun RecentSearchEntry.toJson(): JsonObject = encodeKeeping(RecentSearchEntry.serializer(), this, extra)

/** Null for a stored item that isn't a recent place. */
fun decodeRecentPlace(obj: JsonObject): RecentPlaceEntry? =
    decodeKeeping(RecentPlaceEntry.serializer(), obj) { entry, raw -> entry.copy(extra = raw) }

fun RecentPlaceEntry.toJson(): JsonObject = encodeKeeping(RecentPlaceEntry.serializer(), this, extra)

/** One key space across every kind, so "Cafe" the category and "cafe" the typed query never collide. */
fun recentSearchIdentity(entry: RecentSearchEntry): String {
    if (entry.kind == RecentSearchKind.CATEGORY && !entry.categoryId.isNullOrEmpty()) return "category:${entry.categoryId}"
    if (entry.kind == RecentSearchKind.BRAND && !entry.brandKey.isNullOrEmpty()) return "brand:${entry.brandKey}"
    val normalized = entry.query.trim().lowercase()
    if (entry.kind == RecentSearchKind.ASK) return "ask:$normalized"
    return "text:$normalized"
}

fun recentPlaceIdentity(entry: RecentPlaceEntry): String = "place:${entry.id}"

/** A compact recent from a resolved (possibly partial) place; null without an id. Titled by name, address, coordinates, then [untitled]. */
fun toRecentPlaceEntry(place: Place, untitled: String, now: Long = System.currentTimeMillis()): RecentPlaceEntry? {
    if (place.id.isEmpty()) return null
    val named = place.name?.value?.takeIf { it.isNotEmpty() }
    val address = formatAddress(place).takeIf { it.isNotEmpty() }
    val center = place.geometry?.value?.center
    val coordLabel = center?.takeIf { it.lat.isFinite() && it.lng.isFinite() }
        ?.let { String.format(Locale.ROOT, "%.4f, %.4f", it.lat, it.lng) }
    return RecentPlaceEntry(
        id = place.id,
        title = named ?: address ?: coordLabel ?: untitled,
        subtitle = if (named != null) address else place.description?.value?.takeIf { it.isNotEmpty() },
        icon = place.icon?.icon,
        iconPack = place.icon?.iconPack,
        category = place.icon?.category,
        lat = center?.lat,
        lng = center?.lng,
        at = now,
    )
}
