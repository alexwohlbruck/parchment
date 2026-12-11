package app.parchment.lib.ask

import app.parchment.lib.safeHref
import app.parchment.types.AskAccess
import app.parchment.types.AskExchange
import app.parchment.types.AskPreferences
import app.parchment.types.AskQuota
import app.parchment.types.AskStatus
import app.parchment.types.AskStep
import app.parchment.types.Place
import java.net.URI
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

// Ports of the web's lib/ask/mentions.ts, ask-access.ts, ask-quota.ts and ask-skills.ts.

const val FIND_ON_WEB_SKILL = "find-on-web"

sealed interface AnswerPart {
    data class Text(val text: String) : AnswerPart

    /** The first mention of cited place [index]. */
    data class Mention(val name: String, val index: Int) : AnswerPart
}

/**
 * The answer split around the first mention of each cited name. Longer names win, so "Joe's Pizza Express" isn't read as
 * "Joe's Pizza"; names of two characters or less are skipped.
 */
fun splitMentions(text: String, names: List<String>): List<AnswerPart> {
    val order = names.mapIndexed { index, name -> name.trim() to index }.filter { it.first.length > 2 }.sortedByDescending { it.first.length }
    var parts: List<AnswerPart> = listOf(AnswerPart.Text(text))
    for ((name, mention) in order) {
        val at = parts.indexOfFirst { it is AnswerPart.Text && name in it.text }
        if (at < 0) continue
        val part = (parts[at] as AnswerPart.Text).text
        val start = part.indexOf(name)
        val pieces = listOfNotNull(
            part.substring(0, start).takeIf { it.isNotEmpty() }?.let(AnswerPart::Text),
            AnswerPart.Mention(name, mention),
            part.substring(start + name.length).takeIf { it.isNotEmpty() }?.let(AnswerPart::Text),
        )
        parts = parts.take(at) + pieces + parts.drop(at + 1)
    }
    return parts
}

/** Whether Ask shows at all: hidden where no key exists or the user turned it off. */
fun isAskOffered(access: AskAccess?): Boolean = when (access) {
    null, AskAccess.NotConfigured, AskAccess.TurnedOff -> false
    else -> true
}

/** `GET /ask/access`'s answer. */
fun decodeAskAccess(json: JsonObject): AskAccess {
    fun string(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull
    if ((json["allowed"] as? JsonPrimitive)?.booleanOrNull == true) {
        if (string("keySource") == "own") return AskAccess.Own
        val quota = (json["quota"] as? JsonObject)?.let { runCatching { lenient.decodeFromJsonElement(AskQuota.serializer(), it) }.getOrNull() }
        return AskAccess.System(quota)
    }
    return when (string("reason")) {
        "not-permitted" -> AskAccess.NotPermitted
        "turned-off" -> AskAccess.TurnedOff
        "quota-exceeded" -> AskAccess.QuotaExceeded((json["limit"] as? JsonPrimitive)?.intOrNull ?: 0, string("resetsAt").orEmpty())
        else -> AskAccess.NotConfigured
    }
}

private val lenient = Json { ignoreUnknownKeys = true }

/** The day an allowance refills, as the server counts months in UTC: month and day in [locale]. */
fun formatResetDay(resetsAt: String, locale: Locale = Locale.getDefault()): String = try {
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMMd")
    DateTimeFormatter.ofPattern(pattern, locale).withZone(ZoneOffset.UTC).format(Instant.parse(resetsAt))
} catch (_: DateTimeParseException) {
    resetsAt
}

/** An exchange as the model reads it back in a follow-up; a skill's prompt stays on the server. */
fun turnQuestion(question: String, skill: String?) = if (skill == FIND_ON_WEB_SKILL) "Find \"$question\" on the web" else question

/** The tool's Lucide icon (`TOOL_ICONS`). */
fun toolIcon(tool: String) = when (tool) {
    "find_categories" -> "Tag"
    "browse_category" -> "LayoutList"
    "get_place" -> "Info"
    "locate" -> "MapPin"
    "places_within_reach" -> "Timer"
    "search_along_route" -> "Route"
    "plan_trip" -> "Navigation"
    "travel_times" -> "Clock"
    "transit_trips", "transit_departures" -> "TrainFront"
    "weather" -> "CloudSun"
    "bikeshare_nearby" -> "Bike"
    "saved_places", "collection_places" -> "Bookmark"
    "my_vehicles" -> "Car"
    "web_search", "find_place_on_web" -> "Globe"
    else -> "Search"
}

private val WORD = Regex("""\s*\S+\s*""")

/** The reveal's words: each run of non-spaces with the spaces around it, so the words join back into the text. */
fun revealWords(text: String): List<String> = WORD.findAll(text).map { it.value }.toList()

/** A web lookup that found exactly one place opens it straight away, as if its card were tapped. */
fun loneWebPlace(exchange: AskExchange?): Place? {
    if (exchange == null || exchange.status != AskStatus.Done || exchange.places.size != 1) return null
    if (exchange.steps.none { it.tool == "find_place_on_web" && it.status == AskStep.DONE }) return null
    return exchange.places[0].place
}

/** This month's questions on the server's key (`AskUsageSection.vue`). The meter turns to the error colour at 90 %. */
data class AskUsage(val used: Int, val limit: Int, val resetsAt: String) {
    val isNearLimit: Boolean get() = limit > 0 && used.toDouble() / limit >= 0.9
}

/** Usage with a limit, or past it; none on the user's own key or with no limit. */
fun askUsage(access: AskAccess?): AskUsage? = when (access) {
    is AskAccess.System -> access.quota?.takeIf { it.limit > 0 }?.let { AskUsage(it.used, it.limit, it.resetsAt) }
    is AskAccess.QuotaExceeded -> AskUsage(access.limit, access.limit, access.resetsAt)
    else -> null
}

/** Only `http(s)` links open. */
fun webUrl(url: String?): String? = safeHref(url)?.takeIf { it.startsWith("http", ignoreCase = true) }

/** A source's site (`siteName`): the host without `www.`, else the URL as given. */
fun siteName(url: String): String = runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: url

/** The account's `ask` section, each field falling back to its default (`DEFAULT_ASK_PREFERENCES`). */
fun askPreferences(json: JsonObject?): AskPreferences {
    fun flag(key: String) = (json?.get(key) as? JsonPrimitive)?.booleanOrNull ?: true
    val days = (json?.get("keepDays") as? JsonPrimitive)?.intOrNull ?: 30
    return AskPreferences(
        enabled = flag("enabled"),
        suggest = flag("suggest"),
        shareLocation = flag("shareLocation"),
        webSearch = flag("webSearch"),
        saveHistory = flag("saveHistory"),
        keepDays = if (days in ASK_KEEP_DAYS_OPTIONS) days else 30,
    )
}

fun AskPreferences.toJson() = buildJsonObject {
    put("enabled", enabled)
    put("suggest", suggest)
    put("shareLocation", shareLocation)
    put("webSearch", webSearch)
    put("saveHistory", saveHistory)
    put("keepDays", keepDays)
}
