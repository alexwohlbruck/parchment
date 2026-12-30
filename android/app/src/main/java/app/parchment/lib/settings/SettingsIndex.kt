package app.parchment.lib.settings

import java.text.Normalizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The web's `settings-index.ts`, as exported to `settings-index.json`. */
@Serializable
data class SettingsIndexPage(
    val pageId: String,
    val permissions: JsonElement? = null,
    val admin: Boolean = false,
    val sections: List<SettingsIndexSection> = emptyList(),
) {
    /** A `PermissionRule`: one id, `{ all }` or `{ any }`. */
    fun allows(granted: Set<String>): Boolean = when (val rule = permissions) {
        null -> true
        is JsonPrimitive -> rule.contentOrNull in granted
        is JsonObject -> {
            val all = rule.ids("all")
            val any = rule.ids("any")
            (all.isNotEmpty() && all.all { it in granted }) || any.any { it in granted }
        }
        else -> false
    }

    private fun JsonObject.ids(key: String) = (this[key] as? JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }
}

@Serializable
data class SettingsIndexSection(
    val id: String,
    val titleKey: String,
    val descriptionKey: String? = null,
    val keywords: List<String> = emptyList(),
    val items: List<SettingsIndexItem> = emptyList(),
)

@Serializable
data class SettingsIndexItem(
    val titleKey: String,
    val descriptionKey: String? = null,
    val keywords: List<String> = emptyList(),
)

/** One search target: a section, or an item that lands on its section. */
data class SettingsSearchEntry(
    val pageId: String,
    val sectionId: String,
    val title: String,
    val subtitle: String,
    val haystack: String,
)

/** Sections the app renders, as `page.section`. Each later feature adds its own. */
val SHIPPED_SECTIONS = setOf(
    "account.user", "account.identity", "account.security", "account.sessions", "account.passkeys",
    "behavior.language", "behavior.map-behavior", "behavior.location", "behavior.units", "behavior.battery-saver", "behavior.location-sharing",
    "behavior.home-screen", "behavior.floor-numbering",
    "navigation.modes", "navigation.trip-preference", "navigation.routing", "navigation.routing-walking", "navigation.routing-biking",
    "navigation.routing-transit", "navigation.routing-driving", "navigation.guidance", "navigation.voice", "navigation.location-marker",
    "navigation.vehicles",
    "ask.ask", "ask.ask-data", "ask.ask-history", "ask.ask-key",
    "connections.assistants", "connections.access-tokens", "connections.developers",
    "appearance.app-theme", "appearance.configuration", "appearance.controls", "appearance.style",
    "integrations.integrations", "system-integrations.system-integrations",
    "users.users", "users.roles", "users.permissions", "reports.reports",
)

/** Items under a shipped section whose row the app leaves out. */
val OMITTED_ITEMS = setOf(
    "settings.appearance.appTheme.uiTheme.title",
    "settings.appearance.appTheme.radius.title",
    "settings.appearance.appTheme.uiScale.title",
    "settings.mapSettings.controls.zoom",
    "settings.mapSettings.controls.scale",
    "settings.mapSettings.controls.streetView",
    "settings.mapSettings.controls.locate",
    "settings.mapSettings.controls.camera",
)

/** Sections the apps never render, which page subtitles skip as the web does when billing is off. */
private val HIDDEN_SECTIONS = setOf("subscription")

object SettingsIndex {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): List<SettingsIndexPage> = json.decodeFromString(text)

    /**
     * One entry per section and per item (`searchEntries`), for the pages [granted] allows and the
     * [shipped] sections. [translate] gives null for a key it doesn't have.
     */
    fun searchEntries(
        pages: List<SettingsIndexPage>,
        granted: Set<String>,
        translate: (String) -> String?,
        shipped: Set<String> = SHIPPED_SECTIONS,
        omitted: Set<String> = OMITTED_ITEMS,
    ): List<SettingsSearchEntry> = pages.filter { it.allows(granted) }.flatMap { page ->
        val pageTitle = translate(pageTitleKey(page.pageId)) ?: page.pageId
        page.sections.filter { "${page.pageId}.${it.id}" in shipped }.flatMap { section ->
            val sectionTitle = translate(section.titleKey) ?: section.id
            val sectionEntry = SettingsSearchEntry(
                page.pageId, section.id, sectionTitle, pageTitle,
                haystack(sectionTitle, section.descriptionKey?.let(translate), pageTitle, section.keywords),
            )
            val items = section.items.filter { it.titleKey !in omitted }.map { item ->
                val title = translate(item.titleKey) ?: item.titleKey
                SettingsSearchEntry(
                    page.pageId, section.id, title, joinDistinct(pageTitle, sectionTitle),
                    haystack(title, item.descriptionKey?.let(translate), "$pageTitle $sectionTitle", item.keywords),
                )
            }
            listOf(sectionEntry) + items
        }
    }

    /**
     * Up to [limit] entries, best first; ties keep index order. Letters in order are looked for within one title
     * word: across more they match nearly anything ("roles" in "Road labels").
     */
    fun search(entries: List<SettingsSearchEntry>, query: String, limit: Int = 12): List<SettingsSearchEntry> {
        val q = fold(query.trim())
        if (q.isEmpty()) return emptyList()
        val words = q.split(WHITESPACE)
        return entries
            .mapNotNull { entry -> rank(entry, q, words)?.let { entry to it } }
            .sortedBy { it.second }
            .take(limit)
            .map { it.first }
    }

    /** The first three section names under a page row, or nothing when the one section is the page itself (`subtitleFor`). */
    fun subtitleFor(page: SettingsIndexPage, translate: (String) -> String?): String {
        val titles = page.sections.filter { it.id !in HIDDEN_SECTIONS }.map { translate(it.titleKey) ?: it.id }
        if (titles.isEmpty()) return ""
        val pageTitle = translate(pageTitleKey(page.pageId)) ?: page.pageId
        if (titles.size == 1 && titles[0].trim() == pageTitle.trim()) return ""
        return titles.take(SUBTITLE_SECTION_LIMIT).joinToString(" · ")
    }

    fun pageTitleKey(pageId: String) = "settings.$pageId.title"

    private fun rank(entry: SettingsSearchEntry, q: String, words: List<String>): Int? {
        val title = fold(entry.title)
        val haystack = fold(entry.haystack)
        return when {
            title.startsWith(q) -> 1
            title.split(WORD_BREAK).any { it.startsWith(q) } -> 2
            title.contains(q) -> 3
            words.all { haystack.contains(it) } -> 4
            title.split(WORD_BREAK).any { isSubsequence(q.replace(WHITESPACE, ""), it) } -> 5
            else -> null
        }
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        var i = 0
        for (c in haystack) if (i < needle.length && c == needle[i]) i++
        return i == needle.length
    }

    private fun fold(text: String) =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(COMBINING_MARKS, "").lowercase()

    private fun haystack(title: String, description: String?, context: String, keywords: List<String>) =
        (listOf(title, description.orEmpty(), context) + keywords).filter { it.isNotEmpty() }.joinToString(" ").lowercase()

    private fun joinDistinct(pageTitle: String, sectionTitle: String) =
        if (pageTitle == sectionTitle) pageTitle else "$pageTitle · $sectionTitle"

    private const val SUBTITLE_SECTION_LIMIT = 3
    private val WHITESPACE = Regex("\\s+")
    private val WORD_BREAK = Regex("[^\\p{L}\\p{N}]+")
    private val COMBINING_MARKS = Regex("\\p{Mn}+")
}
