package app.parchment.lib.library

import app.parchment.types.Bookmark
import app.parchment.types.DecryptedPoint

// The web's lib/library/collection-points.ts.

/** A private collection's point, shaped like a bookmark row for the shared list UI. */
fun pointAsBookmark(point: DecryptedPoint, ownerUserId: String): Bookmark = Bookmark(
    id = point.id,
    externalIds = point.externalIds,
    name = point.name,
    address = point.address,
    lat = point.lat,
    lng = point.lng,
    icon = point.icon,
    iconPack = point.iconPack,
    iconColor = point.iconColor,
    frequentType = point.frequentType,
    userId = ownerUserId,
    createdAt = point.createdAt.orEmpty(),
    updatedAt = point.updatedAt ?: point.createdAt.orEmpty(),
)

/** A public collection's place, shaped like a bookmark row; the link never names its owner. */
fun publicPlaceAsBookmark(place: Bookmark): Bookmark = place.copy(userId = "")
