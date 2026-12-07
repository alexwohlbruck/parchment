package app.parchment.lib.recents

import app.parchment.lib.mapmarker.MarkerImageSpec
import app.parchment.lib.mapmarker.MarkerShape
import app.parchment.lib.mapmarker.PlaceMark
import app.parchment.lib.mapmarker.markerPaint
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentPlaceMarkersTest {
    private fun recent(
        id: String,
        lat: Double? = 40.7,
        lng: Double? = -74.0,
        icon: String? = null,
        iconPack: String? = null,
        category: String? = null,
    ) = RecentPlaceEntry(id = id, title = id, lat = lat, lng = lng, icon = icon, iconPack = iconPack, category = category, at = 0)

    private val colors = mapOf("food_and_drink" to "#d97706", "park" to "#16a34a", "default" to "#64748b")
    private val categoryColor: CategoryColorResolver = { colors[it] ?: colors.getValue("default") }

    private fun ids(places: List<RecentPlaceEntry>) = places.map { it.id }

    @Test fun `keeps the newest entries up to the limit`() {
        val entries = listOf("osm/node/1", "osm/node/2", "osm/node/3").map { recent(it) }
        assertEquals(listOf("osm/node/1", "osm/node/2"), ids(selectRecentPlaceMarkers(entries, emptyList(), limit = 2)))
    }

    @Test fun `skips transit lines and entries without coordinates`() {
        val entries = listOf(
            recent("transit-route/mta:A", lat = null, lng = null),
            recent("transit-route/mta:B"),
            recent("osm/node/1", lat = null),
            recent("osm/node/2"),
        )
        assertEquals(listOf("osm/node/2"), ids(selectRecentPlaceMarkers(entries, emptyList())))
    }

    @Test fun `leaves saved and selected places to their own markers`() {
        val entries = listOf("osm/node/1", "osm/way/2", "coords/40.7/-74", "osm/node/4").map { recent(it) }
        val result = selectRecentPlaceMarkers(
            entries,
            saved = listOf(mapOf("osm" to "way/2"), mapOf("coords" to "40.7/-74")),
            selectedId = "osm/node/4",
        )
        assertEquals(listOf("osm/node/1"), ids(result))
    }

    @Test fun `fills the limit from older entries when newer ones are excluded`() {
        val entries = listOf("osm/node/1", "osm/node/2", "osm/node/3").map { recent(it) }
        val result = selectRecentPlaceMarkers(entries, saved = listOf(mapOf("osm" to "node/1")), limit = 2)
        assertEquals(listOf("osm/node/2", "osm/node/3"), ids(result))
    }

    @Test fun `draws the place in its category colour, as a POI marker is`() {
        val spec = recentPlaceMarkerSpec(
            recent("osm/node/1", icon = "cafe", iconPack = "maki", category = "food_and_drink"),
            categoryColor,
            true,
        )
        assertEquals(MarkerImageSpec(MarkerShape.Disc, "maki", "cafe", markerPaint("#d97706", MarkerShape.Disc, true)), spec)
    }

    @Test fun `falls back to the default colour and a history glyph when the place has neither`() {
        assertEquals(
            MarkerImageSpec(MarkerShape.Disc, "lucide", "History", markerPaint("#64748b", MarkerShape.Disc, false)),
            recentPlaceMarkerSpec(recent("coords/1/2"), categoryColor, false),
        )
    }

    @Test fun `builds one point per place, ranked newest first`() {
        val places = listOf(recent("osm/node/1", lng = -73.9), recent("osm/node/2"))
        val marks = listOf(
            PlaceMark("poi|badge-park|#a|#b|#c|#d", "#b"),
            PlaceMark("poi|badge-lucide:History|#e|#f|#g|#d", "#f"),
        )
        val features = buildRecentPlacesGeoJSON(places, marks)["features"]!!.jsonArray.map { it.jsonObject }
        assertEquals(2, features.size)
        assertEquals(
            listOf(-73.9, 40.7),
            features[0]["geometry"]!!.jsonObject["coordinates"]!!.jsonArray.map { it.jsonPrimitive.content.toDouble() },
        )
        assertEquals(
            buildJsonObject {
                put("id", "osm/node/1")
                put("name", "osm/node/1")
                put("markerImage", marks[0].image)
                put("ink", "#b")
                put("sortKey", 0)
            },
            features[0]["properties"],
        )
        assertEquals(JsonPrimitive(1), features[1]["properties"]!!.jsonObject["sortKey"])
    }
}
