package app.parchment.lib.mapmarker

import app.parchment.lib.color.TintVariant
import app.parchment.lib.color.getCustomColorTint
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkerPaintTest {
    @Test fun `a plated marker takes the solid tint`() {
        val tint = getCustomColorTint("#d97706", TintVariant.Solid, false)!!
        assertEquals(MarkerPaint(tint.background, tint.foreground, tint.ring!!), markerPaint("#d97706", MarkerShape.Disc, false))
    }

    @Test fun `a bare glyph takes the ghost tint over the flavour's halo`() {
        val tint = getCustomColorTint("#d97706", TintVariant.Ghost, true)!!
        assertEquals(MarkerPaint(null, tint.foreground, "#0D0D0D"), markerPaint("#d97706", MarkerShape.Glyph, true))
    }

    @Test fun `an unparseable colour draws a flat marker rather than none`() {
        assertEquals(MarkerPaint("nope", "#FFFFFF", "#FFFFFF"), markerPaint("nope", MarkerShape.Disc, false))
        assertEquals(MarkerPaint(null, "nope", "#FFFFFF"), markerPaint("nope", MarkerShape.Glyph, false))
    }

    @Test fun `an image id joins the spec with pipes, leaving a missing plate empty`() {
        val spec = MarkerImageSpec(MarkerShape.Glyph, "lucide", "Star", MarkerPaint(null, "#a", "#b"))
        assertEquals("pm|glyph|lucide|Star||#a|#b", markerImageId(spec))
    }
}
