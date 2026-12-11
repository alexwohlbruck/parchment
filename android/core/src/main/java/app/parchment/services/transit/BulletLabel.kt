package app.parchment.services.transit

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.parchment.lib.transit.LabelNudge
import app.parchment.lib.transit.labelNudge

/** [label]'s [LabelNudge] in this paint's typeface and size. */
fun Paint.labelNudge(label: String): LabelNudge {
    if (label.isEmpty()) return LabelNudge(0f, 0f)
    val left = Paint(this).apply { textAlign = Paint.Align.LEFT }
    val ink = left.inkBounds(label)
    return labelNudge(measureText(label), ink.left, ink.right, left.inkBounds("H").height())
}

private fun Paint.inkBounds(text: String) = RectF().also { bounds ->
    Path().apply { getTextPath(text, 0, text.length, 0f, 0f, this) }.computeBounds(bounds, true)
}
