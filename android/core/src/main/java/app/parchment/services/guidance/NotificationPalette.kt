package app.parchment.services.guidance

import android.app.Notification
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import app.parchment.lib.guidance.LiveProgress
import app.parchment.lib.guidance.LiveSegment
import app.parchment.lib.guidance.LiveSegmentKind
import app.parchment.lib.color.parseCssColor

/** The live notifications' colours, from the system's dynamic palette in the current light or dark. */
class NotificationPalette(private val context: Context) {
    val dark get() = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private fun system(light: Int, night: Int) = context.getColor(if (dark) night else light)

    val accent get() = system(android.R.color.system_accent1_600, android.R.color.system_accent1_200)
    val onAccent get() = system(android.R.color.system_accent1_0, android.R.color.system_accent1_800)
    val walk get() = system(android.R.color.system_neutral2_500, android.R.color.system_neutral2_400)
    val onWalk get() = system(android.R.color.system_neutral2_0, android.R.color.system_neutral2_900)
    private val card get() = system(android.R.color.system_neutral1_100, android.R.color.system_neutral1_900)
    private val ink get() = system(android.R.color.system_neutral1_900, android.R.color.system_neutral1_100)

    fun parse(hex: String?): Int? = hex?.let { parseCssColor("#" + it.removePrefix("#")) }

    /** Too close to the card to see: a white or pale grey line on a light card, a black one on a dark. A saturated colour still shows. */
    fun vanishes(color: Int): Boolean {
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(color, it) }
        return hsl[1] < MAX_GREY_SATURATION && ColorUtils.calculateContrast(color, card) < MIN_CONTRAST
    }

    /** A line's colour on the bar, or the card's ink where the line's own colour would vanish. */
    fun line(hex: String?): Int? = parse(hex)?.let { if (vanishes(it)) ink else it }

    /** A stretch of the bar: walks neutral, rides in their line's colour, the rest the accent. */
    fun segment(segment: LiveSegment?): Int = when (segment?.kind) {
        LiveSegmentKind.Walk -> walk
        LiveSegmentKind.Ride -> line(segment.lineColor) ?: accent
        else -> accent
    }

    /** Ink that reads on [segment]'s colour. */
    fun onSegment(segment: LiveSegment?): Int = when (segment?.kind) {
        LiveSegmentKind.Walk -> onWalk
        LiveSegmentKind.Ride -> inkOn(segment(segment))
        else -> onAccent
    }

    /** The bar's segments, points and position as a `ProgressStyle`: the same on the phone (23c) and the watch (31h). */
    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    fun progressStyle(model: LiveProgress, percent: Int): Notification.ProgressStyle = Notification.ProgressStyle()
        .setStyledByProgress(true)
        .setProgressSegments(model.segments.map { Notification.ProgressStyle.Segment(it.length).setColor(segment(it)) })
        .setProgressPoints(model.points.map { Notification.ProgressStyle.Point(it.position).setColor(line(it.lineColor) ?: accent) })
        .setProgress(model.atPercent(percent))

    /** The outline a bullet needs to stand off the card, if any. */
    fun outline(fill: Int): Int? = if (vanishes(fill)) ColorUtils.setAlphaComponent(ink, OUTLINE_ALPHA) else null

    /** Near-black or white, whichever reads on [fill]. */
    fun inkOn(fill: Int): Int = if (ColorUtils.calculateLuminance(fill) > 0.4) DARK_INK else LIGHT_INK

    private companion object {
        const val MIN_CONTRAST = 1.5
        const val MAX_GREY_SATURATION = 0.25f
        const val OUTLINE_ALPHA = 90
        const val DARK_INK = 0xFF111111.toInt()
        const val LIGHT_INK = 0xFFFFFFFF.toInt()
    }
}
