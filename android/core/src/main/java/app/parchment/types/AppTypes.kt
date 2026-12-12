package app.parchment.types

/**
 * How a content view's sheet rests, like the web's route `meta.sheet`: a [peekDp] collapsed
 * height, an optional middle height covering [half] of the screen, then full. It opens one
 * step up from the peek. With [headerControls] the view draws the sheet's back and close in its own header.
 */
data class SheetMeta(
    val peekDp: Int = 125,
    val half: Float? = 0.5f,
    val dismissable: Boolean = true,
    val headerControls: Boolean = false,
)
