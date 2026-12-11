package app.parchment.services.map

import android.graphics.Bitmap
import app.parchment.lib.mapdaynight.DAYNIGHT_HEIGHT
import app.parchment.lib.mapdaynight.DAYNIGHT_WIDTH
import app.parchment.lib.mapdaynight.renderDayNight
import java.io.File

/**
 * The day/night image for a moment. A style loads it from [file], written fresh before each build,
 * since the engine only takes a source's attribution from the style; later redraws go straight to the source.
 */
class DayNightImages(dir: File) {
    val file = File(dir, "daynight.png")

    fun bitmap(epochMillis: Long): Bitmap =
        Bitmap.createBitmap(renderDayNight(DAYNIGHT_WIDTH, DAYNIGHT_HEIGHT, epochMillis), DAYNIGHT_WIDTH, DAYNIGHT_HEIGHT, Bitmap.Config.ARGB_8888)

    /** Writes the image for [epochMillis] and returns its URL. */
    fun write(epochMillis: Long): String {
        file.parentFile?.mkdirs()
        val bitmap = bitmap(epochMillis)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return "file://${file.absolutePath}"
    }
}
