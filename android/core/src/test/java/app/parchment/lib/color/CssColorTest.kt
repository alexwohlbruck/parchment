package app.parchment.lib.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CssColorTest {
    @Test
    fun `parses hsl as the web themes write it`() {
        assertEquals(0xFF808080.toInt(), parseCssColor("hsl(0, 0%, 50%)"))
        assertEquals(0xFF212936.toInt(), parseCssColor("hsl(218, 24%, 17%)"))
        assertEquals(0xFFF4F4F4.toInt(), parseCssColor("hsl(0, 0%, 95.5%)"))
    }

    @Test
    fun `parses alpha and the other notations`() {
        assertEquals(0x80FFFFFF.toInt(), parseCssColor("hsla(0, 0%, 100%, 0.5)"))
        assertEquals(0x80FF0033.toInt(), parseCssColor("rgba(255, 0, 51, 50%)"))
        assertEquals(0xFFFF0000.toInt(), parseCssColor("#f00"))
        assertEquals(0x8000FF00.toInt(), parseCssColor("#00ff0080"))
    }

    @Test
    fun `rejects what it cannot read`() {
        assertNull(parseCssColor("transparent"))
        assertNull(parseCssColor("hsl(1, 2)"))
        assertNull(parseCssColor("#12345"))
    }
}
