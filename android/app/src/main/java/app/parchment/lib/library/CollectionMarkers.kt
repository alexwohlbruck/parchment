package app.parchment.lib.library

import app.parchment.lib.mapmarker.MarkerImageSpec
import app.parchment.lib.mapmarker.MarkerShape
import app.parchment.lib.mapmarker.PlaceMark
import app.parchment.lib.mapmarker.markerPaint
import app.parchment.types.Bookmark
import app.parchment.lib.layers.featureCollection
import app.parchment.lib.layers.pointFeature
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

// The web's lib/library/collection-markers.ts: each place wears its list row's look, tinted as a search result is.

/** A theme colour id or CSS colour → a CSS colour a map can paint. */
typealias ColorResolver = (String) -> String

private fun isDrawable(bookmark: Bookmark) = bookmark.lat.isFinite() && bookmark.lng.isFinite()

fun collectionMarkerColor(bookmark: Bookmark, resolveColor: ColorResolver): String =
    resolveColor(frequentChipMeta(bookmark).color)

fun collectionMarkerSpec(bookmark: Bookmark, resolveColor: ColorResolver, isDark: Boolean): MarkerImageSpec {
    val look = frequentChipMeta(bookmark)
    return MarkerImageSpec(
        shape = MarkerShape.Disc,
        pack = look.iconPack,
        name = look.icon,
        paint = markerPaint(collectionMarkerColor(bookmark, resolveColor), MarkerShape.Disc, isDark),
    )
}

fun drawableBookmarks(bookmarks: List<Bookmark>): List<Bookmark> = bookmarks.filter(::isDrawable)

/** One point per place; [marks] lines up with [bookmarks], which must already be drawable. List order wins label collisions. */
fun buildCollectionMarkersGeoJSON(bookmarks: List<Bookmark>, marks: List<PlaceMark>): JsonObject =
    featureCollection(
        bookmarks.mapIndexed { index, bookmark ->
            pointFeature(bookmark.lng, bookmark.lat) {
                put("id", bookmark.id)
                put("name", bookmark.name)
                put("markerImage", marks[index].image)
                put("ink", marks[index].ink)
                put("sortKey", index)
            }
        },
    )
