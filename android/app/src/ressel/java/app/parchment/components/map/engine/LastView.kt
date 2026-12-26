package app.parchment.components.map.engine

import android.content.Context
import app.parchment.lib.map.MapCamera
import java.io.File
import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val SAME_DEGREES = 1e-6
private const val SAME_ZOOM = 1e-3

/** What the map last showed, on which screen: the next start opens the engine with it before the settings are read. */
@Serializable
internal data class LastView(
    val tiles: String,
    val look: Look,
    val lat: Double,
    val lng: Double,
    val zoom: Double,
    val bearing: Double,
    val pitch: Double,
    /** The view's size in pixels. */
    val width: Int,
    val height: Int,
    val density: Double,
    val screenWidth: Int,
    val screenHeight: Int,
) {
    /** Whether the screen is the same and as it was held, so that the view will have its size again. */
    fun fits(context: Context) = with(context.resources.displayMetrics) {
        widthPixels == screenWidth && heightPixels == screenHeight && density.toDouble() == this@LastView.density
    }

    fun isAt(camera: MapCamera) =
        abs(camera.lat - lat) < SAME_DEGREES && abs(camera.lng - lng) < SAME_DEGREES && abs(camera.zoom - zoom) < SAME_ZOOM &&
            abs(camera.bearing - bearing) < SAME_ZOOM && abs(camera.pitch - pitch) < SAME_ZOOM

    fun write(context: Context) {
        runCatching {
            val part = File(context.noBackupFilesDir, "$FILE.part")
            part.writeText(json.encodeToString(serializer(), this))
            part.renameTo(file(context))
        }
    }

    companion object {
        private const val FILE = "last-map-view.json"
        private val json = Json { ignoreUnknownKeys = true }

        private fun file(context: Context) = File(context.noBackupFilesDir, FILE)

        fun read(context: Context): LastView? = runCatching { json.decodeFromString(serializer(), file(context).readText()) }.getOrNull()

        fun of(context: Context, tiles: String, at: MapCamera, look: Look, width: Int, height: Int): LastView {
            val screen = context.applicationContext.resources.displayMetrics
            return LastView(
                tiles, look, at.lat, at.lng, at.zoom, at.bearing, at.pitch,
                width, height, screen.density.toDouble(), screen.widthPixels, screen.heightPixels,
            )
        }
    }
}
