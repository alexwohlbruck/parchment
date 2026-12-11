package app.parchment.lib.command

/** What a palette section is headed by: a category, the page a contextual command belongs to, or Frequent. */
sealed interface PaletteHeading {
    data class Category(val category: CommandCategory) : PaletteHeading
    data class Context(val name: String) : PaletteHeading
    data object Suggested : PaletteHeading
}

data class PaletteSection(val heading: PaletteHeading, val commands: List<Command>)

/**
 * The web's `groupByCategory`: one group per category in the categories' order, or, with [byRelevance], in the order of
 * each group's best-ranked item, so the top search hit stays on top.
 */
fun groupByCategory(commands: List<Command>, byRelevance: Boolean = false): List<Pair<CommandCategory, List<Command>>> {
    val order = if (byRelevance) commands.map { it.category }.distinct() else CommandCategory.entries
    return order.map { category -> category to commands.filter { it.category == category } }.filter { it.second.isNotEmpty() }
}

/** The web's `groupByContext`: contextual commands under the page they came from, in first-seen order. */
fun groupByContext(commands: List<Command>): List<Pair<String, List<Command>>> =
    commands.filter { it.context != null }.groupBy { it.context!! }.toList()

/**
 * The palette's command list (`commandGroups`): contextual commands first, then the frequently used ones, then every
 * other command by category. While typing, only the closest five matches can be promoted, so a command used often can't
 * jump ahead of the one being spelled out.
 */
fun paletteSections(commands: List<Command>, contextual: List<Command>, query: String, uses: List<CommandUse>, now: Long): List<PaletteSection> {
    val filtered = filterCommands(commands, query)
    val suggested = suggestCommands(if (query.isNotBlank()) filtered.take(SUGGESTED_COMMAND_LIMIT) else filtered, uses, now) { it.id }
    val promoted = suggested.toSet()
    val byCategory = groupByCategory(filtered.filter { it !in promoted }, byRelevance = query.isNotBlank())
    return groupByContext(filterCommands(contextual, query)).map { (name, items) -> PaletteSection(PaletteHeading.Context(name), items) } +
        listOfNotNull(suggested.takeIf { it.isNotEmpty() }?.let { PaletteSection(PaletteHeading.Suggested, it) }) +
        byCategory.map { (category, items) -> PaletteSection(PaletteHeading.Category(category), items) }
}

fun filterCommands(commands: List<Command>, query: String): List<Command> =
    fuzzyFilter(commands, query) { listOf(it.name, it.description, it.keywords) }

fun filterOptions(options: List<ArgumentOption>, query: String): List<ArgumentOption> =
    fuzzyFilter(options, query) { listOf(it.name, it.description) }
