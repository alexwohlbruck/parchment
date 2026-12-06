package app.parchment.lib.library

import app.parchment.types.Bookmark
import app.parchment.types.Collection

fun bookmark(
    id: String = "bm-1",
    name: String = "Cafe",
    lat: Double = 35.2,
    lng: Double = -80.8,
    icon: String = "coffee",
    iconPack: String = "maki",
    iconColor: String = "#d97706",
    frequentType: String? = null,
    collectionIds: List<String>? = null,
    externalIds: Map<String, String> = mapOf("osm" to "node/1"),
) = Bookmark(
    id = id,
    externalIds = externalIds,
    name = name,
    lat = lat,
    lng = lng,
    icon = icon,
    iconPack = iconPack,
    iconColor = iconColor,
    frequentType = frequentType,
    userId = "u",
    collectionIds = collectionIds,
)

fun collection(id: String = "c", name: String? = null, scheme: String = "user-e2ee") =
    Collection(id = id, userId = "u", scheme = scheme, resharingPolicy = "owner-only", name = name)
