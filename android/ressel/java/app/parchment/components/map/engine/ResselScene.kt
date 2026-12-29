package app.parchment.components.map.engine

import dev.ressel.ResselMap
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The web demo's theme sun (310° azimuth, 60° elevation) and summer foliage. */
internal fun ResselMap.demoTheme(theme: String, dark: Boolean) {
    setTheme(theme, dark)
    setSun(310.0, 60.0)
    setSeasons("false")
}

internal fun ResselMap.indoorMaps(enabled: Boolean) {
    if (enabled) showFloors("") else hideFloors()
}

private val PLACE_NAMES = listOf("places", "nature")
private val ROAD_NAMES = listOf("roads", "routes")
private val POI_NAMES = listOf("food", "shops", "culture", "health", "outdoors", "education", "lodging", "civic", "other")

/** What of the map shows, in the groups the web's `ressel-strategy.ts` switches. */
internal fun sceneParts(buildings: Boolean, objects: Boolean, placeLabels: Boolean, roadLabels: Boolean,
                        poi: Boolean, transit: Boolean, network: Boolean, guiding: Boolean): String = buildJsonObject {
    // Temporary detail while following, independent of the normal automatic road setting.
    put("navigationRoads", guiding)
    put("landCover", true)
    put("borders", true)
    put("shading", true)
    put("sky", true)
    put("stars", true)
    put("buildings", buildings)
    put("facades", buildings)
    put("landmarks", buildings)
    put("trees", objects)
    putJsonObject("names") {
        PLACE_NAMES.forEach { put(it, placeLabels) }
        ROAD_NAMES.forEach { put(it, roadLabels) }
        POI_NAMES.forEach { put(it, poi && !guiding) }
        put("airports", transit && !guiding)
        put("transport", transit && !network && !guiding)
    }
}.toString()
