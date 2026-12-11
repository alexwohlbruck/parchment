package app.parchment.components.map

import app.parchment.lib.about.Credits
import app.parchment.lib.about.MapAttribution
import org.maplibre.android.maps.MapLibreMap

/** The data providers the loaded style's sources credit, in a fixed order. */
fun mapAttributions(map: MapLibreMap): List<MapAttribution> =
    map.style?.sources.orEmpty().mapNotNull { it.attribution?.takeIf(String::isNotBlank) }
        .flatMap(Credits::parseAttributionHtml)
        .sortedBy { it.title.trimStart('©', ' ').lowercase() }
