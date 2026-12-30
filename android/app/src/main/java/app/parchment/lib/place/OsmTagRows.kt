package app.parchment.lib.place

import app.parchment.lib.i18n.Translate
import app.parchment.lib.safeHref
import app.parchment.lib.text.formatWord
import app.parchment.lib.units.formatElevation
import java.util.Locale

// `formatValue` and `groupDisplay` from the web's components/place/widgets/OsmTagsWidget.vue.

/** A value as shown, the raw value it copies, and its link when it is one. */
data class TagValueRow(val id: String, val label: String, val text: String, val rawValue: String, val href: String?, val nested: Boolean)

/** One group of rows, under a [caption] when the root has no value of its own. */
data class TagGroupDisplay(val id: String, val caption: String?, val rows: List<TagValueRow>)

class OsmTagFormatter(
    private val t: Translate,
    private val metric: Boolean,
    private val floors: FloorNumbering = FloorNumbering.ZeroBased,
    private val locale: Locale = Locale.getDefault(),
) {
    /** The translated label, else the English one, else the key title-cased. */
    fun label(key: String): String {
        val i18nKey = "place.osmTags.labels.${osmKeyToI18nKey(key)}"
        return t(i18nKey, emptyMap()).takeIf { it != i18nKey } ?: getOsmTagLabel(key)
    }

    private fun knownLabel(key: String): String? = if (getOsmTagLabel(key) != formatWord(key)) label(key) else null

    fun value(key: String, value: String): Pair<String, String?> {
        safeHref(value)?.let { return value to it }
        if (key == "level") floors.level(value)?.let { return it to null }
        if (key in LENGTH_KEYS) METRES_RE.find(value.trim())?.let { return formatElevation(it.groupValues[1].toDouble(), metric) to null }
        if (key in DATE_KEYS) formatOsmDate(value, locale)?.let { return it to null }
        if (';' in value) return value.split(';').map { formatWord(it.trim()) }.filter { it.isNotEmpty() }.joinToString(", ") to null
        if (key == "maxspeed" && Regex("^\\d+$").matches(value)) return t("place.osmTags.speedLimit", mapOf("value" to value)) to null
        val word = when (value) {
            "yes" -> "general.yes"
            "no" -> "general.no"
            "only", "limited", "designated", "permissive" -> "place.osmTags.values.$value"
            else -> null
        }
        return (word?.let { t(it, emptyMap()) } ?: formatWord(value)) to null
    }

    private fun row(key: String, label: String, value: String, nested: Boolean = false): TagValueRow {
        val (text, href) = value(key, value)
        return TagValueRow(key, label, text, value, href, nested)
    }

    /** A lone sub-tag reads as one prefixed row; a root with a value or several sub-tags nests them. */
    fun group(group: TagGroup): TagGroupDisplay {
        val rootLabel = label(group.rootKey)
        val only = group.subtags.singleOrNull()
        if (group.rootValue == null && only != null) {
            val label = knownLabel(only.fullKey) ?: "$rootLabel · ${label(only.subKey)}"
            return TagGroupDisplay(group.rootKey, null, listOf(row(only.fullKey, label, only.value)))
        }
        val nested = group.subtags.map { row(it.fullKey, knownLabel(it.fullKey) ?: label(it.subKey), it.value, nested = true) }
        if (group.rootValue == null) return TagGroupDisplay(group.rootKey, rootLabel, nested)
        return TagGroupDisplay(group.rootKey, null, listOf(row(group.rootKey, rootLabel, group.rootValue)) + nested)
    }

    fun groups(tags: Map<String, String>): List<TagGroupDisplay> = groupOsmTags(tags).map(::group)
}
