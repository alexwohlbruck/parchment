package app.parchment.lib.moderation

import app.parchment.types.AttributedValue
import app.parchment.types.OsmNote
import app.parchment.types.Review
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `lib/moderation/author-key.ts`: who wrote a piece of content, as blocks and reports key it. */
object AuthorKey {
    fun parchment(handle: String) = "parchment:${handle.lowercase()}"
    fun osm(uid: Long) = "osm:$uid"
    fun review(review: AttributedValue<Review>): String? =
        review.value.authorName?.trim()?.takeIf { it.isNotEmpty() }?.let { "${review.sourceId}:$it" }
    fun note(note: OsmNote): String? = note.comments.firstOrNull()?.uid?.let(::osm)

    /** `author-source.ts`: the service a key names, for the second line of a blocked row. */
    fun source(key: String): String = when (val namespace = key.substringBefore(':')) {
        "parchment" -> "Parchment"
        "osm" -> "OpenStreetMap"
        "mangrove" -> "Mangrove"
        else -> namespace.replaceFirstChar { it.uppercase() }
    }
}

@Serializable
enum class ReportContentType(val wire: String) {
    @SerialName("review") Review("review"),
    @SerialName("note") Note("note"),
    @SerialName("ask-answer") AskAnswer("ask-answer"),
    @SerialName("user") User("user");

    val labelKey: String get() = "settings.reports.types." + if (this == AskAnswer) "askAnswer" else wire
}

@Serializable
enum class ReportReason(val labelKey: String) {
    @SerialName("spam") Spam("moderation.reasons.spam"),
    @SerialName("offensive") Offensive("moderation.reasons.offensive"),
    @SerialName("harassment") Harassment("moderation.reasons.harassment"),
    @SerialName("false-info") FalseInfo("moderation.reasons.falseInfo"),
    @SerialName("other") Other("moderation.reasons.other"),
}

@Serializable
data class ReportContext(
    val text: String? = null,
    val authorName: String? = null,
    val placeId: String? = null,
    val placeName: String? = null,
    val url: String? = null,
)

/** `report-target.ts`: something a user can report, and block the author of when it has one. */
data class ReportTarget(
    val contentType: ReportContentType,
    val contentId: String,
    val authorKey: String? = null,
    val authorName: String? = null,
    val context: ReportContext,
) {
    /** `contentKey` in `author-key.ts`: how the server lists what this user reported. */
    val contentKey: String get() = "${contentType.wire}:$contentId"

    companion object {
        private const val TEXT_LIMIT = 2000

        fun review(review: AttributedValue<Review>, placeId: String?, placeName: String?) = ReportTarget(
            ReportContentType.Review, "${review.sourceId}:${review.value.id}", AuthorKey.review(review), review.value.authorName,
            ReportContext(review.value.text.take(TEXT_LIMIT), review.value.authorName, placeId, placeName, review.value.url),
        )

        fun note(note: OsmNote): ReportTarget {
            val opening = note.comments.firstOrNull()
            return ReportTarget(ReportContentType.Note, note.id.toString(), AuthorKey.note(note), opening?.user,
                ReportContext(opening?.text?.take(TEXT_LIMIT), opening?.user))
        }

        fun askAnswer(id: String, text: String, question: String?) = ReportTarget(
            ReportContentType.AskAnswer, id,
            context = ReportContext((question?.let { "Q: $it\n\nA: $text" } ?: text).take(TEXT_LIMIT)),
        )

        fun user(handle: String) = ReportTarget(ReportContentType.User, handle, AuthorKey.parchment(handle), handle, ReportContext(authorName = handle))
    }
}
