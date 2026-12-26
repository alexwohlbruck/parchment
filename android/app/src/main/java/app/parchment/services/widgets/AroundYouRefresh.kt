package app.parchment.services.widgets

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import app.parchment.AppContainer
import app.parchment.lib.widgets.AROUND_YOU_SIZES
import app.parchment.lib.widgets.MapFrame
import app.parchment.lib.widgets.MapSnapshotInfo
import app.parchment.lib.widgets.mapSnapshotKey
import app.parchment.lib.widgets.needsRedraw
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import app.parchment.services.map.MapLibreStart
import org.maplibre.android.snapshotter.MapSnapshotter

/**
 * Around you's maps (23i): Glance can't host the engine, so the app draws the user's own basemap around the last fix with
 * the engine's snapshotter, at each widget size, light and dark, and the widget lays friends and places on it.
 */
object AroundYouRefresh {
    /** Sharp enough on the home screen, and well inside RemoteViews' bitmap budget. */
    private const val MAX_PIXEL_RATIO = 2f

    suspend fun refresh(
        context: Context,
        container: AppContainer,
        nowMs: Long,
        at: Coordinates? = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) },
        server: String = container.serverStore.selected.value,
    ) {
        val here = at ?: return
        val maps = container.widgetStore.cache().maps.toMutableMap()
        val ratio = minOf(context.resources.displayMetrics.density, MAX_PIXEL_RATIO)
        for (dark in listOf(false, true)) {
            val keys = AROUND_YOU_SIZES.filter { (family) ->
                val drawn = maps[mapSnapshotKey(family, dark)]
                needsRedraw(drawn, here, nowMs) || drawn?.let { container.widgetStore.picture(it.file).length() == 0L } == true
            }
            if (keys.isEmpty()) continue
            val variant = container.mapStore.settings.value.variant(dark)
            val style = WidgetTransit.attempt { container.basemapStyleService.load(variant, server, container.mapStore.settings.value.mapProjection) } ?: continue
            for ((family, size, zoom) in keys) {
                val frame = MapFrame(here.lat, here.lng, zoom, size.first, size.second)
                val bitmap = snapshot(context, style.json, frame, ratio) ?: continue
                val name = "around-you-${mapSnapshotKey(family, dark)}.jpg"
                // Written aside and moved into place, so a process killed mid-write never leaves an empty map behind.
                val file = container.widgetStore.picture(name)
                val partial = File(file.path + ".part")
                partial.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                if (!partial.renameTo(file)) continue
                maps[mapSnapshotKey(family, dark)] = MapSnapshotInfo(name, frame, nowMs)
            }
        }
        container.widgetStore.update { it.copy(maps = maps) }
    }

    private suspend fun snapshot(context: Context, json: String, frame: MapFrame, ratio: Float): Bitmap? = withContext(Dispatchers.Main) {
        MapLibreStart.ensure(context)
        val options = MapSnapshotter.Options(frame.width.toInt(), frame.height.toInt())
            .withStyleBuilder(Style.Builder().fromJson(json))
            .withCameraPosition(CameraPosition.Builder().target(LatLng(frame.lat, frame.lng)).zoom(frame.zoom).build())
            .withPixelRatio(ratio)
            .withLogo(false)
        val snapshotter = MapSnapshotter(context, options)
        suspendCancellableCoroutine { continuation ->
            snapshotter.start({ continuation.resume(it.bitmap) }, { continuation.resume(null) })
            continuation.invokeOnCancellation { snapshotter.cancel() }
        }
    }
}
