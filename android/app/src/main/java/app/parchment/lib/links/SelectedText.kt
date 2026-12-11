package app.parchment.lib.links

/** What a text selection sent to *Search in Parchment* opens: a link or `geo:` URI it consists of, else a search. */
sealed interface SelectionTarget {
    data class Link(val url: String) : SelectionTarget
    data class Search(val query: String) : SelectionTarget
}

const val SELECTION_QUERY_MAX = 200

fun selectionTarget(text: CharSequence?): SelectionTarget? {
    val query = text?.toString()?.replace(Regex("""\s+"""), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    firstLink(query)?.takeIf { it == query }?.let { return SelectionTarget.Link(it) }
    return SelectionTarget.Search(query.take(SELECTION_QUERY_MAX).trim())
}
