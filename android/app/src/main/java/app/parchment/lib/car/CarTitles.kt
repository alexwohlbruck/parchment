package app.parchment.lib.car

/** Character budgets for the shorter forms of a title, longest first. */
val CAR_TITLE_LIMITS = listOf(36, 28, 20, 14)

/**
 * A title and its shorter forms, each cut at the end on a word where it can and closed with an ellipsis, for a host to
 * pick the longest that fits; a host left to cut a long title itself may drop its start.
 */
fun carTitleVariants(title: String, limits: List<Int> = CAR_TITLE_LIMITS): List<String> {
    val full = title.trim().replace(WHITESPACE, " ")
    return (listOf(full) + limits.filter { full.length > it }.map { shorten(full, it) }).distinct()
}

private fun shorten(text: String, limit: Int): String {
    val room = limit - 1
    val space = text.lastIndexOf(' ', room)
    val cut = if (space >= room / 2) text.substring(0, space) else text.substring(0, room)
    return cut.trimEnd { it.isWhitespace() || it in DANGLING } + "…"
}

private val WHITESPACE = Regex("\\s+")
private const val DANGLING = "&,-–—·/:;+"
