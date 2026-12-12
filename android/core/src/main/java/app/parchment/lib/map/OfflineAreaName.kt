package app.parchment.lib.map

/** What a new offline area is called: the smallest town-like area around its centre, made unique among the saved ones. */
object OfflineAreaName {
    data class Container(val name: String, val placeType: String?)

    /** The server's English preset names for neighbourhoods, suburbs and towns. */
    private val settlements = setOf("neighborhood", "neighbourhood", "suburb", "quarter", "borough", "hamlet", "village", "town", "city")

    /** [containers] run most specific first, as the server lists them; the address is the fallback. */
    fun pick(containers: List<Container>, neighborhood: String?, locality: String?, region: String?): String? =
        containers.firstOrNull { it.placeType?.lowercase() in settlements && it.name.isNotEmpty() }?.name
            ?: listOf(neighborhood, locality, region).firstOrNull { !it.isNullOrBlank() }

    /** [name], else `name · dated`, else that with a count, whichever no saved area uses yet. */
    fun unique(name: String, taken: Collection<String>, dated: String): String {
        val used = taken.toSet()
        if (name !in used) return name
        val withDate = "$name · $dated"
        if (withDate !in used) return withDate
        return generateSequence(2) { it + 1 }.map { "$withDate · $it" }.first { it !in used }
    }
}
