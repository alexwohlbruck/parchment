package app.parchment.components.map

import app.parchment.lib.about.Credits
import app.parchment.lib.about.MapAttribution
import org.maplibre.android.maps.MapLibreMap

/** The drawn 3D tiles' data credits, then the providers the loaded style's sources credit. */
fun mapAttributions(map: MapLibreMap): List<MapAttribution> =
    Credits.mapAttributions(
        meshCredits = map.meshCredits?.toList().orEmpty(),
        sourceAttributions = map.style?.sources.orEmpty().mapNotNull { it.attribution?.takeIf(String::isNotBlank) },
    )
