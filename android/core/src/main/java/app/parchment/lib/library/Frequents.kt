package app.parchment.lib.library

import app.parchment.types.Bookmark
import app.parchment.types.FrequentType

// The web's lib/library/frequents.ts. A frequent's look is fixed by its type, never by the bookmark row.

/** Canonical frequent types, each with a fixed icon, colour and label. */
val FREQUENT_TYPES = listOf(FrequentType.HOME, FrequentType.WORK, FrequentType.SCHOOL)

/** [icon] is a Lucide name, [labelKey] an i18n key, [color] a theme colour id. */
data class FrequentMeta(val icon: String, val labelKey: String, val color: String)

val FREQUENT_META: Map<String, FrequentMeta> = mapOf(
    FrequentType.HOME to FrequentMeta("Home", "library.types.home", "cobalt"),
    FrequentType.WORK to FrequentMeta("Briefcase", "library.types.work", "iris"),
    FrequentType.SCHOOL to FrequentMeta("GraduationCap", "library.types.school", "forest"),
)

const val CUSTOM_FREQUENT_ICON = "Star"
const val CUSTOM_FREQUENT_COLOR = "amber"
const val CUSTOM_FREQUENT_LABEL_KEY = "library.types.custom"

fun isCanonicalFrequent(type: String?): Boolean = type in FREQUENT_TYPES

private val FREQUENT_ORDER = FREQUENT_TYPES + FrequentType.CUSTOM

/** Home, Work and School in that order, then custom frequents. */
fun frequentRank(type: String?): Int = FREQUENT_ORDER.indexOf(type).let { if (it < 0) FREQUENT_ORDER.size else it }

/** How a chip renders. [labelKey] is set for canonical types (translate it); [title] otherwise. */
data class FrequentChipMeta(
    val icon: String,
    val iconPack: String,
    val color: String,
    val labelKey: String? = null,
    val title: String? = null,
)

fun frequentChipMeta(
    frequentType: String?,
    name: String,
    icon: String,
    iconPack: String?,
    iconColor: String,
): FrequentChipMeta {
    if (frequentType != null && isCanonicalFrequent(frequentType)) {
        val meta = FREQUENT_META.getValue(frequentType)
        return FrequentChipMeta(meta.icon, "lucide", meta.color, labelKey = meta.labelKey)
    }
    if (frequentType == FrequentType.CUSTOM) {
        return FrequentChipMeta(CUSTOM_FREQUENT_ICON, "lucide", CUSTOM_FREQUENT_COLOR, title = name)
    }
    return FrequentChipMeta(icon, iconPack ?: "lucide", iconColor, title = name)
}

fun frequentChipMeta(bookmark: Bookmark): FrequentChipMeta =
    frequentChipMeta(bookmark.frequentType, bookmark.name, bookmark.icon, bookmark.iconPack, bookmark.iconColor)

/** `osm/node/123` → `{osm: node/123}`, splitting on the first slash; empty without a provider prefix. */
fun deriveExternalIds(id: String): Map<String, String> {
    val slash = id.indexOf('/')
    if (slash == -1) return emptyMap()
    val provider = id.substring(0, slash)
    val value = id.substring(slash + 1)
    if (provider.isEmpty() || value.isEmpty()) return emptyMap()
    return mapOf(provider to value)
}
