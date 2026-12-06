package app.parchment.lib.place

import app.parchment.types.AttributedValue
import app.parchment.types.Place
import app.parchment.types.RelatedParent

// The web's lib/place/related-places.ts.

/** Enough of a place to draw a related parent as a row. */
fun parentToPlace(parent: RelatedParent): Place = Place(
    id = parent.id,
    name = parent.name.takeIf { it.isNotEmpty() }?.let { AttributedValue<String?>(it, "", "") },
    placeType = parent.placeType.takeIf { it.isNotEmpty() }?.let { AttributedValue(it, "", "") },
    icon = parent.icon,
)
