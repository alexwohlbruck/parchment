package app.parchment.services.feedback

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.MultipartFile
import app.parchment.lib.feedback.FeedbackScreenshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** The server's feedback board (`feedback.service.ts`). */
class FeedbackService(private val api: ApiClient) {
    @Serializable
    data class Board(val id: String, val name: String, val description: String? = null)

    @Serializable
    data class Boards(val boards: List<Board>, val portalLoginEnabled: Boolean = false)

    @Serializable
    private data class Submitted(val url: String? = null)

    @Serializable
    private data class PortalLogin(val url: String)

    suspend fun boards(): Boards = api.get("feedback/boards")

    /** The submitted post's page, when the board gives one. */
    suspend fun submit(boardId: String, title: String, content: String, screenshots: List<FeedbackScreenshot>): String? {
        val files = screenshots.mapIndexed { i, shot -> MultipartFile("screenshots", "screenshot-${i + 1}.${shot.extension}", shot.bytes, shot.mediaType) }
        val body = api.upload("feedback", listOf("boardId" to boardId, "title" to title, "content" to content), files)
        return api.decode<Submitted>(body).url
    }

    /** A signed-in link to the board, or to one post on it. */
    suspend fun portalLogin(postUrl: String? = null): String {
        val body = buildJsonObject { postUrl?.let { put("postUrl", JsonPrimitive(it)) } }
        return api.decode<PortalLogin>(api.send("POST", "feedback/portal-login", body.toString())).url
    }
}
