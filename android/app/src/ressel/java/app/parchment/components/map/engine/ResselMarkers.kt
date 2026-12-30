package app.parchment.components.map.engine

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.LABEL_HALO
import app.parchment.components.map.MARKER_PLATE_SIZE
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.map.glyphSize
import app.parchment.components.map.labelName
import app.parchment.components.map.markers.LiveFamily
import app.parchment.components.map.markers.LivePlateRenderer
import app.parchment.components.map.rememberPoiBadges
import app.parchment.components.map.rememberRecentPlaces
import app.parchment.components.map.rememberSavedPlaces
import app.parchment.components.map.themeColorHex
import app.parchment.lib.color.TintVariant
import app.parchment.lib.color.getCustomColorTint
import app.parchment.lib.library.collectionMarkerSpec
import app.parchment.lib.library.drawableBookmarks
import app.parchment.lib.mapmarker.markerImageId
import app.parchment.lib.recents.recentPlaceMarkerSpec
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.stores.place.colorFor
import app.parchment.types.Coordinates
import app.parchment.types.Place
import dev.ressel.ResselMap
import java.nio.ByteBuffer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The names of the overlays a tap is looked up in. */
internal const val SAVED_OVERLAY = "saved"
internal const val COLLECTION_OVERLAY = "collection"
internal const val RECENTS_OVERLAY = "recents"
internal const val SEARCH_OVERLAY = "search"
private const val LIVE_PREFIX = "live-"

internal val LiveFamily.overlay get() = LIVE_PREFIX + name.lowercase()

/** One place with its picture; [ink] colours its name, or its dot. */
internal data class ResselMark(
    val id: String,
    val at: Coordinates,
    val picture: String,
    val name: String = "",
    val ink: String = "#000000",
    val opacity: Float = 1f,
)

/** The app's drawings the library has been given, by the ids MapLibre's layers use too. */
internal class ResselPictures(private val map: ResselMap, private val density: Float) {
    private val given = mutableSetOf<String>()

    /** [name], after [draw] has been given to the library under it. */
    fun give(name: String, draw: () -> Bitmap): String {
        if (given.add(name)) map.putPicture(name, draw(), density)
        return name
    }
}

/** A bitmap keeps its colours multiplied by their opacity, as the library wants them. */
internal fun ResselMap.putPicture(name: String, bitmap: Bitmap, density: Float) {
    val pixels = ByteBuffer.allocate(bitmap.byteCount)
    bitmap.copyPixelsToBuffer(pixels)
    putPicture(name, bitmap.width.toLong(), bitmap.height.toLong(), density.toDouble(), pixels.array(), false)
}

/** Everything the app marks with a badge: recents, saved places, the open collection, search results, stops and live marks. */
@Composable
internal fun ResselMarkerEffects(map: ResselMap, state: MapCanvasState, dark: Boolean) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val pictures = remember(map) { ResselPictures(map, context.resources.displayMetrics.density) }
    val renderer = remember(context) { MarkerRenderer(context) }
    val plates = remember(context) { LivePlateRenderer(context) }
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val badges = rememberPoiBadges()
    val flavor = if (dark) "dark" else "light"

    /** A place's badge as the basemap draws its own, and the ink of its name. */
    fun badge(place: Place?): Pair<String, String>? {
        val (colors, metrics) = badges ?: return null
        val category = place?.let(::getSearchResultCategory) ?: "default"
        val icon = place?.let(::getSearchResultIconName) ?: "MapPin"
        val pack = place?.let(::getSearchResultIconPack) ?: "lucide"
        val parts = colors.colors(category, flavor) ?: colors.colors("default", flavor) ?: return null
        val color = palette.colorFor(category, dark)
        return pictures.give("search-badge|$pack|$icon|$category|$flavor") { renderer.badge(pack, icon, parts, metrics) } to
            (getCustomColorTint(color, TintVariant.Solid, dark)?.foreground ?: color)
    }

    val recents = rememberRecentPlaces(state)
    Overlay(map, RECENTS_OVERLAY, listOf(recents, palette, dark), recentsLook(dark)) {
        markThings(recents.map { entry ->
            val spec = recentPlaceMarkerSpec(entry, { palette.colorFor(it, dark) }, dark)
            ResselMark(entry.id, Coordinates(entry.lat!!, entry.lng!!), pictures.give(markerImageId(spec)) { renderer.marker(spec) }, entry.title, spec.paint.ink)
        })
    }

    val saved = rememberSavedPlaces(state).orEmpty()
    val savedThings = { savedThings(saved, dark, pictures, renderer) }
    Overlay(map, SAVED_OVERLAY, listOf(saved), savedDotLook(dark), savedThings)
    Overlay(map, "$SAVED_OVERLAY-glyphs", listOf(saved, dark), savedGlyphLook(), savedThings)

    val open by container.collectionsStore.openPlaces.collectAsStateWithLifecycle()
    val collection = remember(open) { drawableBookmarks(open) }
    LaunchedEffect(collection) { state.savedPlaceLookup = state.savedPlaceLookup + collection.associateBy { it.id } }
    BadgeOverlays(map, COLLECTION_OVERLAY, order = 14, listOf(collection, dark), dark) {
        collection.map { bookmark ->
            val spec = collectionMarkerSpec(bookmark, ::themeColorHex, dark)
            ResselMark(bookmark.id, Coordinates(bookmark.lat, bookmark.lng), pictures.give(markerImageId(spec)) { renderer.marker(spec) }, bookmark.name, spec.paint.ink)
        }
    }

    val results = state.searchResults.orEmpty()
    BadgeOverlays(map, SEARCH_OVERLAY, order = 16, listOf(results, palette, badges, dark), dark) {
        results.mapNotNull { place ->
            val center = place.geometry?.value?.center ?: return@mapNotNull null
            val (picture, ink) = badge(place) ?: return@mapNotNull null
            ResselMark(place.id, center, picture, labelName(place).orEmpty(), ink)
        }
    }

    val stops = state.directions?.stops.orEmpty()
    Overlay(map, "stops", listOf(stops, palette, badges, dark), stopsLook(dark)) {
        markThings(stops.mapNotNull { stop ->
            val (picture, ink) = if (stop.plain) {
                pictures.give("stop-plain|$flavor") { renderer.plainStop(dark) } to if (dark) "#F5F5F5" else "#1A1A1A"
            } else badge(stop.place) ?: return@mapNotNull null
            ResselMark(stop.index.toString(), stop.point, picture, stop.label, ink)
        })
    }

    LiveFamily.entries.forEach { family ->
        val marks = state.liveMarks[family].orEmpty()
        Overlay(map, family.overlay, listOf(marks), badgeLook(LIVE_ORDER + family.ordinal)) {
            markThings(marks.map { ResselMark(it.id, it.at, pictures.give(it.plate.imageId) { plates.draw(it.plate) }, opacity = it.opacity) })
        }
    }
}

private const val LIVE_ORDER = 21

/** Badges that always show, over names that give way. */
@Composable
private fun BadgeOverlays(map: ResselMap, name: String, order: Int, keys: List<Any?>, dark: Boolean, marks: () -> List<ResselMark>) {
    Overlay(map, "$name-names", keys, nameLook(order, dark)) { markThings(marks()) }
    Overlay(map, name, keys, badgeLook(order + 1)) { markThings(marks()) }
}

internal fun markThings(marks: List<ResselMark>): JsonArray = buildJsonArray {
    marks.forEachIndexed { rank, mark ->
        add(
            buildJsonObject {
                put("type", "Feature")
                put("id", mark.id)
                putJsonObject("geometry") {
                    put("type", "Point")
                    put("coordinates", position(mark.at))
                }
                putJsonObject("properties") {
                    put("id", mark.id)
                    put("name", mark.name)
                    put("picture", mark.picture)
                    put("ink", mark.ink)
                    put("opacity", mark.opacity)
                    put("rank", rank)
                }
            },
        )
    }
}

/** A value that changes with the zoom, straight between its [stops]. */
internal fun ramp(vararg stops: Pair<Double, Number>) = buildJsonArray {
    add(JsonPrimitive("interpolate"))
    add(JsonArray(listOf(JsonPrimitive("linear"))))
    add(JsonArray(listOf(JsonPrimitive("zoom"))))
    stops.forEach { (zoom, value) ->
        add(JsonPrimitive(zoom))
        add(JsonPrimitive(value))
    }
}

private fun JsonObjectBuilder.from(zoom: Double) = putJsonArray("zooms") {
    add(JsonPrimitive(zoom))
    add(JsonPrimitive(24))
}

/** The lettering of the basemap's own places. [gap] counts from the icon's edge, or from the place without one. */
private fun JsonObjectBuilder.names(dark: Boolean, maxWidth: Int = 7, gap: Int = 3) = putJsonObject("text") {
    put("size", 13)
    put("color", get("ink"))
    put("halo", LABEL_HALO.getValue(if (dark) "dark" else "light"))
    put("haloWidth", 1.5)
    put("maxWidth", maxWidth)
    put("lineHeight", 1.05)
    put("side", "below")
    put("gap", gap)
}

private fun badgeLook(order: Int): JsonObject = look(order) {
    putJsonObject("points") {
        put("icon", get("picture"))
        put("opacity", get("opacity"))
        put("rank", get("rank"))
        put("whenCrowded", "show")
    }
}

private fun nameLook(order: Int, dark: Boolean) = look(order) {
    putJsonObject("points") {
        put("label", get("name"))
        put("rank", get("rank"))
        put("whenCrowded", "hide")
    }
    names(dark, gap = 13)
}

private fun stopsLook(dark: Boolean) = look(order = 18) {
    putJsonObject("points") {
        put("icon", get("picture"))
        put("label", get("name"))
        put("whenCrowded", "show")
    }
    names(dark, maxWidth = 8)
}

private fun recentsLook(dark: Boolean) = look(order = 10) {
    from(12.0)
    putJsonObject("points") {
        put("icon", get("picture"))
        put("label", get("name"))
        put("rank", get("rank"))
        put("whenCrowded", "hide")
        put("opacity", ramp(12.0 to 0, 13.0 to 1))
    }
    names(dark)
}

/** Dots that grow into the plates of [savedGlyphLook]'s glyphs, at the zooms of `drawSavedPlaces`. */
internal fun savedDotLook(dark: Boolean) = look(order = 12) {
    from(10.0)
    putJsonObject("circles") {
        put("color", get("ink"))
        put("radius", ramp(10.5 to 1, 13.5 to 2.5, 14.0 to 6, 15.0 to MARKER_PLATE_SIZE / 2))
        put("opacity", ramp(10.0 to 0, 10.5 to 1))
        put("edge", LABEL_HALO.getValue(if (dark) "dark" else "light"))
        put("edgeOpacity", ramp(10.0 to 0, 10.5 to 1))
        put("edgeWidth", ramp(13.5 to 0.5, 15.0 to 1.5))
        put("glow", 1)
    }
}

internal fun savedGlyphLook() = look(order = 13) {
    from(13.5)
    putJsonObject("points") {
        put("icon", get("picture"))
        put("whenCrowded", "show")
        put("opacity", ramp(13.5 to 0, 14.0 to 1))
        put("size", ramp(13.5 to glyphSize(2.5f), 14.0 to glyphSize(6f), 15.0 to glyphSize(MARKER_PLATE_SIZE / 2)))
    }
}

internal fun savedThings(saved: List<app.parchment.lib.layers.SavedPlace>, dark: Boolean, pictures: ResselPictures, renderer: MarkerRenderer): JsonArray {
    val contrast = LABEL_HALO.getValue(if (dark) "dark" else "light")
    return markThings(saved.map { place ->
        val glyph = pictures.give("glyph|${place.iconPack}|${place.icon}|$contrast") { renderer.glyph(place.iconPack, place.icon, contrast) }
        ResselMark(place.id, Coordinates(place.lat, place.lng), glyph, ink = place.iconColor)
    })
}
