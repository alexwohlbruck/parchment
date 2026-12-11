package app.parchment.lib.map

import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import kotlin.coroutines.resume

private const val TAG = "ParchmentFrames"

private data class CameraKeyframe(
    val relMs: Long,
    val lat: Double,
    val lng: Double,
    val zoom: Double,
    val pitch: Double,
    val bearing: Double,
)

/** Records every camera move to a CSV file (relMs,lat,lng,zoom,pitch,bearing) for exact 1:1 replay. */
fun startCameraRecording(map: MapLibreMap, file: File): () -> Unit {
    file.parentFile?.mkdirs()
    val writer = BufferedWriter(FileWriter(file, false))
    var startMs = -1L
    var count = 0
    val listener = MapLibreMap.OnCameraMoveListener {
        val pos = map.cameraPosition
        val target = pos.target ?: return@OnCameraMoveListener
        val now = SystemClock.elapsedRealtime()
        if (startMs < 0L) startMs = now
        val rel = now - startMs
        writer.write(
            String.format(
                Locale.US,
                "%d,%.7f,%.7f,%.5f,%.3f,%.3f\n",
                rel,
                target.latitude,
                target.longitude,
                pos.zoom,
                pos.tilt,
                pos.bearing,
            ),
        )
        count++
        if (count % 10 == 0) writer.flush()
    }
    map.addOnCameraMoveListener(listener)
    Log.i(TAG, "record-camera-start file=${file.name}")
    return {
        map.removeOnCameraMoveListener(listener)
        runCatching {
            writer.flush()
            writer.close()
        }
        Log.i(TAG, "record-camera-stop samples=$count file=${file.name}")
    }
}

/** Replays a recorded camera CSV along its exact timeline via Choreographer, interpolating between frames. */
suspend fun replayCameraTrace(map: MapLibreMap, file: File, settleMs: Long = 6_000L) {
    if (!file.isFile) {
        Log.w(TAG, "replay-missing ${file.absolutePath}")
        return
    }
    val frames = file.readLines().mapNotNull { line ->
        val p = line.split(',')
        if (p.size < 6) return@mapNotNull null
        CameraKeyframe(
            relMs = p[0].toLongOrNull() ?: return@mapNotNull null,
            lat = p[1].toDoubleOrNull() ?: return@mapNotNull null,
            lng = p[2].toDoubleOrNull() ?: return@mapNotNull null,
            zoom = p[3].toDoubleOrNull() ?: return@mapNotNull null,
            pitch = p[4].toDoubleOrNull() ?: return@mapNotNull null,
            bearing = p[5].toDoubleOrNull() ?: return@mapNotNull null,
        )
    }
    if (frames.size < 2) {
        Log.w(TAG, "replay-empty file=${file.name}")
        return
    }
    fun moveTo(lat: Double, lng: Double, zoom: Double, pitch: Double, bearing: Double) {
        map.moveCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(lat, lng))
                    .zoom(zoom)
                    .tilt(pitch)
                    .bearing(bearing)
                    .build(),
            ),
        )
    }

    val first = frames.first()
    moveTo(first.lat, first.lng, first.zoom, first.pitch, first.bearing)
    delay(settleMs)

    val durationMs = frames.last().relMs
    val startMs = SystemClock.elapsedRealtime()
    Log.i(TAG, "replay-start frames=${frames.size} durationMs=$durationMs file=${file.name}")

    var idx = 0
    while (true) {
        awaitFrame()
        val elapsed = SystemClock.elapsedRealtime() - startMs
        if (elapsed >= durationMs) {
            val last = frames.last()
            moveTo(last.lat, last.lng, last.zoom, last.pitch, last.bearing)
            break
        }
        while (idx + 1 < frames.size - 1 && frames[idx + 1].relMs < elapsed) {
            idx++
        }
        val a = frames[idx]
        val b = frames[idx + 1]
        val span = (b.relMs - a.relMs).coerceAtLeast(1L)
        val t = ((elapsed - a.relMs).toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        val dBearing = ((b.bearing - a.bearing + 540.0) % 360.0) - 180.0
        moveTo(
            lat = a.lat + (b.lat - a.lat) * t,
            lng = a.lng + (b.lng - a.lng) * t,
            zoom = a.zoom + (b.zoom - a.zoom) * t,
            pitch = a.pitch + (b.pitch - a.pitch) * t,
            bearing = (a.bearing + dBearing * t + 360.0) % 360.0,
        )
    }
    Log.i(TAG, "replay-end elapsedMs=${SystemClock.elapsedRealtime() - startMs}")
}

private suspend fun awaitFrame() = suspendCancellableCoroutine<Unit> { cont ->
    val cb = Choreographer.FrameCallback {
        if (cont.isActive) cont.resume(Unit)
    }
    Choreographer.getInstance().postFrameCallback(cb)
    cont.invokeOnCancellation { Choreographer.getInstance().removeFrameCallback(cb) }
}
