package app.parchment.lib.about

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI

@Serializable
data class CreditLink(val name: String, val url: String)

/** [id] names the brand icon, `ic_brand_<id>`. */
@Serializable
data class SocialLink(val id: String, val name: String, val url: String)

@Serializable
data class AboutLinks(val poweredBy: List<CreditLink>, val contribute: String, val social: List<SocialLink>, val author: CreditLink)

@Serializable
data class Contributor(val name: String, val creditKey: String)

/** [license] is an SPDX expression, when known. */
@Serializable
data class OpenSourceProject(val name: String, val url: String, val license: String? = null)

/** [name] is null for open data, whose heading is translated. */
@Serializable
data class OpenSourceGroup(val name: String?, val platforms: List<String>? = null, val projects: List<OpenSourceProject>)

/** A data provider credited by one of the map's sources. */
data class MapAttribution(val title: String, val url: String?)

/** The About screen's credits, from the JSON files in the web's `lib/about/credits`, which the APK bundles as assets. */
data class Credits(val links: AboutLinks, val contributors: List<Contributor>, val openSource: List<OpenSourceGroup>) {
    val projectCount get() = projectCount(openSource)

    companion object {
        const val PLATFORM = "android"
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(links: String, contributors: String, openSource: String) = Credits(
            json.decodeFromString(links),
            json.decodeFromString(contributors),
            forPlatform(json.decodeFromString(openSource)),
        )

        /** This app's own group and the shared ones. */
        fun forPlatform(groups: List<OpenSourceGroup>) = groups.filter { it.platforms?.contains(PLATFORM) ?: true }

        /** Distinct projects; one shared by several groups counts once. */
        fun projectCount(groups: List<OpenSourceGroup>) = groups.flatMap { group -> group.projects.map { it.url } }.toSet().size

        /** The map's own credits, once each, leaving out providers already under Powered by. */
        fun mapData(attributions: List<MapAttribution>, poweredBy: List<CreditLink>): List<MapAttribution> {
            val credited = poweredBy.mapNotNull { host(it.url) }.toSet()
            return attributions
                .filter { it.title.isNotBlank() && host(it.url) !in credited }
                .distinctBy { it.title }
        }

        private val LINK = Regex("""<a\b[^>]*href\s*=\s*["']([^"']*)["'][^>]*>(.*?)</a>""", RegexOption.IGNORE_CASE)
        private val TAG = Regex("<[^>]+>")
        private val BREAK = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
        private val SEPARATORS = Regex("[|\\n]")

        /** A source's attribution HTML as credits: each link, and any plain text between them. */
        /** The mesh's credits first, in the engine's order, then the sources' alphabetically. */
        fun mapAttributions(meshCredits: List<String>, sourceAttributions: List<String>): List<MapAttribution> =
            meshCredits.map { MapAttribution(it, null) } +
                sourceAttributions.flatMap(::parseAttributionHtml).sortedBy { it.title.trimStart('©', ' ').lowercase() }

        fun parseAttributionHtml(html: String): List<MapAttribution> {
            val links = LINK.findAll(html).map { MapAttribution(text(it.groupValues[2]), it.groupValues[1]) }
            val plain = LINK.replace(html, "|").replace(BREAK, "|").split(SEPARATORS).map { MapAttribution(text(it), null) }
            return (links + plain).filter { it.title.isNotEmpty() && it.url?.startsWith("http") != false && !isImproveMap(it) }.toList()
        }

        private fun isImproveMap(attribution: MapAttribution) = attribution.url?.contains("/feedback") == true

        private fun text(html: String) = TAG.replace(html, "")
            .replace("&copy;", "©").replace("&amp;", "&").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
            .trim().trim(',', ';', '·').trim()

        private fun host(url: String?) = url?.let { runCatching { URI(it).host }.getOrNull() }
    }
}
