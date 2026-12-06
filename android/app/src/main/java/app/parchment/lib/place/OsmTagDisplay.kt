package app.parchment.lib.place

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// The web's lib/place/osm-tag-display.ts.

/** Keys whose values are dates. */
val DATE_KEYS = setOf("start_date", "end_date", "opening_date", "construction:date", "demolished:date", "check_date", "survey:date")

/** Keys whose bare numbers are metres. */
val LENGTH_KEYS = setOf("height", "min_height", "ele", "width", "length", "depth", "diameter", "maxheight", "maxwidth", "maxlength")

val METRES_RE = Regex("""^(-?\d+(?:\.\d+)?)\s*m?$""")

/** `1985`, `1985-06` or `1985-06-15` in the user's locale; null for anything else. */
fun formatOsmDate(value: String, locale: Locale = Locale.getDefault()): String? {
    if (Regex("""^\d{4}$""").matches(value)) return value
    return runCatching {
        when {
            Regex("""^\d{4}-\d{2}$""").matches(value) ->
                YearMonth.parse(value).format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
            Regex("""^\d{4}-\d{2}-\d{2}$""").matches(value) ->
                LocalDate.parse(value).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
            else -> null
        }
    }.getOrNull()
}

private val KEY_PRIORITY = listOf(
    "capacity", "seats", "rooms", "beds",
    "access", "fee", "charge", "toll", "maxstay",
    "wheelchair",
    "indoor", "covered", "lit", "surface", "level", "building:levels",
    "bicycle_parking", "parking", "cargo_bike",
    "drinking_water", "bottle", "seasonal",
    "internet_access",
    "toilets", "shower", "changing_table",
    "smoking",
    "operator", "brand", "network", "ref",
    "delivery", "takeaway", "outdoor_seating", "drive_through",
    "cuisine",
)

data class OsmSubtag(val subKey: String, val fullKey: String, val value: String)

data class TagGroup(val rootKey: String, val rootValue: String? = null, val subtags: List<OsmSubtag> = emptyList())

/** `root:sub` keys grouped under their root, priority keys first, then alphabetical. */
fun groupOsmTags(tags: Map<String, String>): List<TagGroup> {
    val groups = LinkedHashMap<String, TagGroup>()
    for ((key, value) in tags) {
        val colon = key.indexOf(':')
        if (colon == -1) {
            groups[key] = (groups[key] ?: TagGroup(key)).copy(rootValue = value)
        } else {
            val root = key.substring(0, colon)
            val group = groups[root] ?: TagGroup(root)
            groups[root] = group.copy(subtags = group.subtags + OsmSubtag(key.substring(colon + 1), key, value))
        }
    }
    return groups.values.sortedWith { a, b ->
        val ai = KEY_PRIORITY.indexOf(a.rootKey)
        val bi = KEY_PRIORITY.indexOf(b.rootKey)
        when {
            ai != -1 && bi != -1 -> ai - bi
            ai != -1 -> -1
            bi != -1 -> 1
            else -> a.rootKey.compareTo(b.rootKey)
        }
    }
}
