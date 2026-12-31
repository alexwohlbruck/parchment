package app.parchment.lib.about

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Whom to credit for one of the map's flag pictures (`lib/about/flag-credits.ts`). [source] is the page of the original. */
@Serializable
data class FlagCredit(
    val key: String = "",
    val title: String = "",
    val author: String = "",
    val license: String = "",
    val licenseUrl: String = "",
    val source: String = "",
) {
    private val complete
        get() = listOf(key, title, author, license).none(String::isBlank) && listOf(licenseUrl, source).all { it.startsWith("https://") }

    @Serializable
    private data class Answer(val credits: List<FlagCredit> = emptyList())

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The complete credits in an answer; none for anything else. */
        fun parse(body: String): List<FlagCredit> =
            runCatching { json.decodeFromString<Answer>(body).credits.filter { it.complete } }.getOrDefault(emptyList())
    }
}
