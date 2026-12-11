package app.parchment.lib.command

import org.junit.Assert.assertEquals
import org.junit.Test

class PaletteSectionsTest {
    private fun command(id: String, category: CommandCategory = CommandCategory.General, name: String = id, context: String? = null) =
        Command(id = id, name = name, icon = 0, category = category, context = context) {}

    private val engine = command("engine", CommandCategory.Map)
    private val search = command("search")
    private val theme = command("theme", CommandCategory.Appearance)
    private val projection = command("projection", CommandCategory.Map)

    private fun shape(sections: List<PaletteSection>) = sections.map { section ->
        when (val heading = section.heading) {
            is PaletteHeading.Category -> heading.category.name
            is PaletteHeading.Context -> "@${heading.name}"
            PaletteHeading.Suggested -> "Frequent"
        } to section.commands.map { it.id }
    }

    /** The web's `group-by-category.test.ts`. */
    @Test fun ordersGroupsByCategoryAndDefaultsToGeneral() {
        assertEquals(
            listOf(CommandCategory.General to listOf("search"), CommandCategory.Appearance to listOf("theme"), CommandCategory.Map to listOf("engine", "projection")),
            groupByCategory(listOf(engine, search, theme, projection)).map { (c, items) -> c to items.map { it.id } },
        )
    }

    @Test fun ordersGroupsByTheirBestRankedItemWhenSearching() {
        assertEquals(
            listOf(CommandCategory.Map, CommandCategory.General, CommandCategory.Appearance),
            groupByCategory(listOf(engine, search, theme, projection), byRelevance = true).map { it.first },
        )
    }

    @Test fun putsContextualThenFrequentThenCategories() {
        val directions = command("place.directions", context = "Blue Bottle")
        val sections = paletteSections(listOf(search, theme, engine), listOf(directions), "", listOf(CommandUse("engine", 0)), 0)
        assertEquals(
            listOf("@Blue Bottle" to listOf("place.directions"), "Frequent" to listOf("engine"), "General" to listOf("search"), "Appearance" to listOf("theme")),
            shape(sections),
        )
    }

    @Test fun whileTypingOnlyTheClosestMatchesArePromoted() {
        val many = (1..7).map { command("t$it", name = "terrain $it") }
        val uses = listOf(CommandUse("t7", 0))
        val sections = paletteSections(many, emptyList(), "terrain", uses, 0)
        assertEquals(listOf("General"), shape(sections).map { it.first })
    }

    @Test fun filtersContextualCommandsByTheQueryToo() {
        val call = command("place.call", name = "Call", context = "Cafe")
        val share = command("place.share", name = "Share", context = "Cafe")
        assertEquals(listOf("@Cafe" to listOf("place.share")), shape(paletteSections(emptyList(), listOf(call, share), "share", emptyList(), 0)))
    }
}
