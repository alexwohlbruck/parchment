package app.parchment.lib.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

class IconNamesTest {
    private val resources = File("src/main/res/drawable")
    private val lucide = LucideNames.parse(File("src/main/assets/lucide-names.json").readText())
    private val folder = lucide.glyph("Folder")

    @Test
    fun `stored lucide names with and without affixes draw the same glyph`() {
        val glyph = lucide.glyph("TrainFront")
        assertNotEquals(folder, glyph)
        assertEquals(glyph, lucide.glyph("TrainFrontIcon"))
        assertEquals(glyph, lucide.glyph("LucideTrainFront"))
    }

    @Test
    fun `filter resolves although the font calls it funnel`() {
        assertNotEquals(folder, lucide.glyph("Filter"))
        assertEquals(lucide.glyph("Filter"), lucide.glyph("FilterIcon"))
    }

    @Test
    fun `an unknown lucide name draws folder`() {
        assertEquals(folder, lucide.glyph("NotAnIcon"))
        assertEquals(folder, lucide.glyph(null))
    }

    @Test
    fun `maki names map to their drawables and unknown ones to marker`() {
        val exists = { name: String -> File(resources, "$name.xml").exists() }
        assertEquals("maki_bus", makiDrawableName("bus", exists))
        assertEquals("maki_marker", makiDrawableName("not-an-icon", exists))
        assertEquals("maki_fire_station_jp", makiDrawableName("fire-station-JP", exists))
    }
}
