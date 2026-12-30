package app.parchment.lib.place

/** How a building's floors are counted, the web's `FloorNumbering`. */
enum class FloorNumbering(val id: String) {
    ZeroBased("zero-based"), OneBased("one-based");

    /** An OSM `level` as the user counts floors, or null when it reads as is. `level` is zero-based. */
    fun level(value: String): String? {
        if (this != OneBased) return null
        val floor = LEADING_INT.find(value)?.value?.trim()?.toIntOrNull() ?: return null
        return (floor + 1).toString()
    }

    companion object {
        private val LEADING_INT = Regex("^\\s*[+-]?\\d+")

        fun from(id: String?) = entries.find { it.id == id }
    }
}
