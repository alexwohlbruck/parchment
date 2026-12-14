package app.parchment.services.moderation

import app.parchment.lib.api.ApiClient
import app.parchment.lib.moderation.ReportContentType
import app.parchment.lib.moderation.ReportContext
import app.parchment.lib.moderation.ReportReason
import app.parchment.lib.moderation.ReportTarget
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class UserBlock(val id: String, val authorKey: String, val label: String, val createdAt: String = "")

/** The caller's blocks, and what they reported as `contentKey`s. */
@Serializable
data class BlockList(val blocks: List<UserBlock>, val reported: List<String> = emptyList())

@Serializable
private data class OneBlock(val block: UserBlock)

@Serializable
private data class NewReport(
    val contentType: ReportContentType,
    val contentId: String,
    val authorKey: String?,
    val reason: ReportReason,
    val details: String?,
    val context: ReportContext,
)

/** `moderation.service.ts`. */
class ModerationService(private val api: ApiClient) {
    private val json = Json { explicitNulls = false; encodeDefaults = true }

    suspend fun report(server: String, target: ReportTarget, reason: ReportReason, details: String) {
        val body = NewReport(target.contentType, target.contentId, target.authorKey, reason, details.trim().ifEmpty { null }, target.context)
        api.send("POST", "moderation/reports", json.encodeToString(NewReport.serializer(), body), server)
    }

    suspend fun blocks(server: String): BlockList = api.get<BlockList>("moderation/blocks", server)

    suspend fun block(server: String, authorKey: String, label: String): UserBlock =
        api.post<OneBlock>("moderation/blocks", buildJsonObject { put("authorKey", authorKey); put("label", label) }.toString(), server).block

    suspend fun unblock(server: String, id: String) {
        api.send("DELETE", "moderation/blocks/$id", server = server)
    }
}
