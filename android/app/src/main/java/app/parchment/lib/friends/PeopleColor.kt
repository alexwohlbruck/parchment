package app.parchment.lib.friends

// `colorForHandle` (the web's composables/friends/useFriendLocationFeatures.ts).

val PEOPLE_PALETTE = listOf("cobalt", "coral", "forest", "violet", "amber", "teal", "magenta", "iris")

/** The same person gets the same palette colour on every canvas and device: a 31-hash of the handle's UTF-16 code units. */
fun peopleColorName(handle: String): String {
    var hash = 0L
    for (unit in handle) hash = (hash * 31 + unit.code) % 4_294_967_296L
    return PEOPLE_PALETTE[(hash % PEOPLE_PALETTE.size).toInt()]
}
