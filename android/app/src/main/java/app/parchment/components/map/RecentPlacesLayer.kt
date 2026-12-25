package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.mapmarker.PlaceMark
import app.parchment.lib.mapmarker.markerImageId
import app.parchment.lib.mapstyle.basemapPoiLook
import app.parchment.lib.recents.RECENT_PLACES_TOGGLE_ID
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.recents.buildRecentPlacesGeoJSON
import app.parchment.lib.recents.recentPlaceMarkerSpec
import app.parchment.lib.recents.selectRecentPlaceMarkers
import app.parchment.stores.place.colorFor
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

// The web's recent-places-layer.service.ts and `recentPlacesPaint` in core-layers.ts.

private const val SOURCE = "recent-places-source-internal"
private const val LAYER = "recent-places-internal"
private const val SELECTED_PIN = "selected-poi"

/** The last 15 places opened, as faint badges from z12, minus saved places and the open one. Signed in only. */
@Composable
internal fun RecentPlacesEffect(state: MapCanvasState) {
    val context = LocalContext.current
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val shown = rememberRecentPlaces(state)

    LaunchedEffect(state.loadedStyle, shown, palette) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        if (shown.isEmpty()) {
            style.removeLayer(LAYER)
            style.removeSource(SOURCE)
            return@LaunchedEffect
        }
        val flavor = loaded.source.flavor
        val dark = flavor == "dark"
        val renderer = MarkerRenderer(context)
        val marks = shown.map { entry ->
            val spec = recentPlaceMarkerSpec(entry, { category -> palette.colorFor(category, dark) }, dark)
            val id = markerImageId(spec)
            if (style.getImage(id) == null) style.addImage(id, renderer.marker(spec))
            PlaceMark(id, spec.paint.ink)
        }
        style.setGeoJson(SOURCE, buildRecentPlacesGeoJSON(shown, marks).toString())
        val layer = SymbolLayer(LAYER, SOURCE).withProperties(
            PropertyFactory.iconImage(get("markerImage")),
            PropertyFactory.textField(get("name")),
            PropertyFactory.textSize(13f),
            PropertyFactory.textFont(basemapPoiLook(style.json)?.layout?.get("text-font")?.let { lenientFonts(it.toString()) } ?: arrayOf("DIN Pro Medium", "Arial Unicode MS Regular")),
            PropertyFactory.textMaxWidth(7f),
            PropertyFactory.textOffset(arrayOf(0f, 1f)),
            PropertyFactory.textAnchor("top"),
            PropertyFactory.textOptional(true),
            PropertyFactory.textColor(get("ink")),
            PropertyFactory.textHaloColor(LABEL_HALO.getValue(if (dark) "dark" else "light")),
            PropertyFactory.textHaloWidth(1.5f),
            PropertyFactory.symbolSortKey(get("sortKey")),
            PropertyFactory.iconOpacity(interpolate(linear(), zoom(), stop(12, 0), stop(13, 1))),
            PropertyFactory.textOpacity(interpolate(linear(), zoom(), stop(12, 0), stop(13, 1))),
        ).apply { minZoom = 12f }
        style.ensureLayer(layer, listOf("bookmarks-circles-internal", "collection-markers-internal", SELECTED_PIN))
    }
}

/** The recent places to draw, the last one opened first. */
@Composable
internal fun rememberRecentPlaces(state: MapCanvasState): List<RecentPlaceEntry> {
    val container = LocalAppContainer.current
    val entries by container.recentsStore.places.entries.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val points by container.privatePointsStore.points.collectAsStateWithLifecycle()
    val overrides by container.layersStore.layerVisibility.collectAsStateWithLifecycle()
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    val place by container.placeStore.state.collectAsStateWithLifecycle()

    return remember(entries, bookmarks, points, overrides, signedIn, place.place?.id, state.quietBasemap) {
        val visible = signedIn && !state.quietBasemap && (overrides[RECENT_PLACES_TOGGLE_ID] ?: true)
        val saved = bookmarks.map { it.externalIds } + points.values.flatten().map { it.externalIds }
        if (visible) selectRecentPlaceMarkers(entries.reversed(), saved, place.place?.id) else emptyList()
    }
}

/** The recent place under a tap, by its place id. */
internal fun org.maplibre.android.maps.MapLibreMap.recentPlaceAt(tap: android.graphics.PointF, density: Float): String? {
    if (style?.getLayer(LAYER) == null) return null
    val half = 44f * density / 2
    val feature = queryRenderedFeatures(android.graphics.RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half), LAYER).firstOrNull() ?: return null
    return if (feature.hasNonNullValueForProperty("id")) feature.getStringProperty("id") else null
}
