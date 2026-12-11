package app.parchment.lib.command

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyFilterTest {
    private data class Item(val name: String, val description: String? = null)

    private fun filter(items: List<Item>, term: String) = fuzzyFilter(items, term) { listOf(it.name, it.description) }.map { it.name }

    @Test fun anEmptyTermKeepsEverythingInOrder() {
        val items = listOf(Item("b"), Item("a"))
        assertEquals(listOf("b", "a"), filter(items, "  "))
    }

    @Test fun ranksPrefixThenWordStartThenSubstringThenLetters() {
        val items = listOf(Item("Toggle 3D terrain"), Item("Terrain"), Item("Map shadows"), Item("Interrupt"))
        assertEquals(listOf("Terrain", "Toggle 3D terrain", "Interrupt"), filter(items, "terr"))
    }

    @Test fun matchesLettersInOrderWithinOneWord() {
        assertTrue(fuzzyScore("trn", "toggle 3d terrain")!! > fuzzyScore("ran", "toggle 3d terrain")!!)
        assertNull(fuzzyScore("theme", "switch between metric and imperial units"))
        assertNull(fuzzyScore("xyz", "go to page"))
    }

    @Test fun everyWordMustMatchSomeKey() {
        val items = listOf(Item("Toggle theme", "Switch between light and dark"), Item("Map style"))
        assertEquals(listOf("Toggle theme"), filter(items, "theme dark"))
        assertEquals(emptyList<String>(), filter(items, "theme roads"))
    }

    @Test fun ignoresCaseAndAccents() {
        assertEquals(listOf("Idioma español"), filter(listOf(Item("Idioma español")), "ESPANOL"))
    }

    @Test fun aNameMatchBeatsTheSameMatchInTheDescription() {
        val items = listOf(Item("Labels", "Show units"), Item("Units", "Show labels"))
        assertEquals(listOf("Units", "Labels"), filter(items, "units"))
    }
}
