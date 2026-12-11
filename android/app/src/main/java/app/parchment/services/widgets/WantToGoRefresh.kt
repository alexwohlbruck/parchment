package app.parchment.services.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import app.parchment.AppContainer
import app.parchment.lib.place.galleryPhotos
import app.parchment.lib.place.getPlaceRouteFromExternalIds
import app.parchment.lib.place.placeLookup
import app.parchment.lib.router.RoutePath
import app.parchment.lib.widgets.OpenSpan
import app.parchment.lib.widgets.WantToGoPlace
import app.parchment.lib.widgets.openSpans
import app.parchment.lib.widgets.wantToGoCollection
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import app.parchment.lib.geo.distanceMeters
import java.net.URL
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Want to go's side of the refresh job (23i): the places to try near the last fix, with hours and a photo, once a day. */
object WantToGoRefresh {
    private const val MAX_AGE_MS = 24 * 3_600_000L
    private const val PLACES = 12
    private const val PHOTO_SIDE = 720

    suspend fun refresh(context: Context, container: AppContainer, nowMs: Long) {
        if (container.widgetStore.cache().wantToGoAtMs?.let { nowMs - it < MAX_AGE_MS } == true) return
        val bookmarks = container.bookmarksStore.bookmarks.value
        val collections = container.collectionsStore.collections.value.filter { it.archivedAt == null && !it.locked }
        val list = wantToGoCollection(collections, { container.collectionsStore.displayName(it) }, { it.icon }, { c -> bookmarks.count { c.id in it.collectionIds.orEmpty() } })
            ?: return
        val here = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }
        val saved = bookmarks.filter { list.id in it.collectionIds.orEmpty() && it.frequentType == null }
            .sortedBy { b -> here?.let { distanceMeters(Coordinates(b.lat, b.lng), it) } ?: 0.0 }.take(PLACES)
        val places = saved.mapNotNull { bookmark ->
            val route = getPlaceRouteFromExternalIds(bookmark.externalIds) ?: return@mapNotNull null
            val lookup = placeLookup(route) ?: return@mapNotNull null
            val place = WidgetTransit.attempt { container.placeService.fetch(lookup.params) } ?: return@mapNotNull null
            val hours = place.openingHours?.value?.takeIf { !it.isPermanentlyClosed && !it.isTemporarilyClosed } ?: return@mapNotNull null
            val zone = place.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
            val open = if (hours.isOpen24x7) listOf(OpenSpan(nowMs - 3_600_000L, nowMs + 8 * 86_400_000L))
            else openSpans(hours.regularHours.map { Triple(it.day, it.open, it.close) }, zone, nowMs)
            if (open.isEmpty()) return@mapNotNull null
            WantToGoPlace(bookmark.id, bookmark.name, RoutePath.format(route), bookmark.lat, bookmark.lng, savePhoto(container, galleryPhotos(place).firstOrNull()?.url, bookmark.id), open)
        }
        container.widgetStore.update { it.copy(wantToGoList = container.collectionsStore.displayName(list), wantToGo = places, wantToGoAtMs = nowMs) }
    }

    /** A widget-sized copy of the photo in the app's files; widgets can't load from the network. */
    private suspend fun savePhoto(container: AppContainer, url: String?, id: String): String? = url?.let {
        withContext(Dispatchers.IO) {
            WidgetTransit.attempt {
                val bitmap = URL(it).openStream().use(BitmapFactory::decodeStream) ?: return@attempt null
                val scale = minOf(1f, PHOTO_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height))
                val name = "want-to-go-$id.jpg"
                container.widgetStore.picture(name).outputStream().use { out -> bitmap.scale((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt()).compress(Bitmap.CompressFormat.JPEG, 82, out) }
                name
            }
        }
    }
}
