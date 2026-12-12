package app.parchment.wear.lib.place

import app.parchment.lib.color.ThemeColor
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.library.bookmarkFields
import app.parchment.lib.watch.WatchPlace
import app.parchment.types.Bookmark
import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Where *Save* on a place page files it (31o): Home, Work, or one of the user's own plaintext collections. */
sealed interface SaveTarget {
    data class Frequent(val type: String) : SaveTarget
    data class Collection(val id: String, val name: String) : SaveTarget
}

/** What a saved copy of the place records: the details when they came, else what the row knew. Null when it has no id to save by. */
fun bookmarkParams(saved: WatchPlace, place: Place?): CreateBookmarkParams? {
    val colour = ThemeColor.Cobalt.id
    if (place != null && place.externalIds.isNotEmpty()) {
        val center = place.geometry?.value?.center ?: Coordinates(saved.lat, saved.lng)
        return bookmarkFields(place, center, null, colour)
    }
    val key = saved.path?.removePrefix("/place/") ?: saved.id
    val source = key.substringBefore('/', "")
    val id = key.substringAfter('/', "")
    if (source.isEmpty() || id.isEmpty() || saved.kind != null) return null
    return CreateBookmarkParams(mapOf(source to id), saved.name, lat = saved.lat, lng = saved.lng, iconColor = colour)
}

/** The body for `POST /library/bookmarks` when [existing] is null, else for `PUT /library/bookmarks/:id`. */
fun savedBookmarkChange(fields: CreateBookmarkParams, existing: Bookmark?, target: SaveTarget): JsonObject {
    if (existing != null) {
        return buildJsonObject {
            when (target) {
                is SaveTarget.Frequent -> put("frequentType", target.type)
                is SaveTarget.Collection -> putJsonArray("collectionIds") {
                    (existing.collectionIds.orEmpty() + target.id).distinct().forEach { add(it) }
                }
            }
        }
    }
    val base = Json.encodeToJsonElement(CreateBookmarkParams.serializer(), fields).jsonObject
    return JsonObject(
        base.filterValues { it != JsonNull } + buildJsonObject {
            if (target is SaveTarget.Frequent) put("frequentType", target.type)
            putJsonArray("collectionIds") { if (target is SaveTarget.Collection) add(target.id) }
        },
    )
}
