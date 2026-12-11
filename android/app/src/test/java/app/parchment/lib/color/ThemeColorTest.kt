package app.parchment.lib.color

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeColorTest {
    private val stored = listOf(
        "parchment", "ink", "compass", "coral", "amber", "peach", "citrine", "olive", "forest", "moss",
        "teal", "sky", "cobalt", "periwinkle", "indigo", "violet", "iris", "magenta", "primary",
    )

    @Test
    fun `every stored string parses`() {
        assertEquals(stored, stored.map { ThemeColor.parse(it).id })
    }

    @Test
    fun `unknown values fall back to cobalt`() {
        listOf("zinc", "blue", "", null).forEach { assertEquals(ThemeColor.Cobalt, ThemeColor.parse(it)) }
    }
}
