package app.parchment.services.sync

import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.MutationEntry
import app.parchment.services.storage.OfflineIdEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

enum class MutationStatus(val value: String) {
    Pending("pending"), Syncing("syncing"), Failed("failed");

    companion object {
        fun of(value: String) = entries.firstOrNull { it.value == value } ?: Pending
    }
}

/** One entry in the offline queue; [payload] and [label] are sealed by the vault at rest. */
data class QueuedMutation(
    val id: String,
    val type: String,
    val payload: JsonElement,
    val label: String,
    val createdAt: Long,
    val attempts: Int = 0,
    val status: MutationStatus = MutationStatus.Pending,
    val key: String? = null,
    val error: String? = null,
)

@Serializable
private data class SealedBody(val payload: JsonElement, val label: String)

/** Where the queue persists; the account database, or memory in tests. */
interface QueueStorage {
    suspend fun load(): List<QueuedMutation>
    suspend fun insert(entry: QueuedMutation)
    suspend fun replaceBody(entry: QueuedMutation)
    suspend fun setStatus(entry: QueuedMutation)
    suspend fun delete(id: String)
    suspend fun offlineIds(): Map<String, String>
    suspend fun mapId(tempId: String, serverId: String)
    suspend fun clearOfflineIds()
}

/** The `mutations` and `offline_ids` tables. An entry that won't open is dropped and logged. */
class MutationRepository(private val session: AccountSession) : QueueStorage {
    private val mutations = session.database.mutations()
    private val offlineIds = session.database.offlineIds()

    /** Entries in queue order, with any left `syncing` by a killed process back to `pending`. */
    override suspend fun load(): List<QueuedMutation> {
        mutations.resumeSyncing()
        return mutations.all().mapNotNull { entry ->
            open(entry) ?: run {
                mutations.delete(entry.id)
                null
            }
        }
    }

    override suspend fun insert(entry: QueuedMutation) {
        mutations.insert(entry.id, entry.type, entry.key, seal(entry), entry.createdAt)
    }

    override suspend fun replaceBody(entry: QueuedMutation) = mutations.replace(entry.id, seal(entry), entry.createdAt)

    override suspend fun setStatus(entry: QueuedMutation) = mutations.setStatus(entry.id, entry.status.value, entry.attempts, entry.error)

    override suspend fun delete(id: String) = mutations.delete(id)

    override suspend fun offlineIds(): Map<String, String> = offlineIds.all().associate { it.tempId to it.serverId }

    override suspend fun mapId(tempId: String, serverId: String) = offlineIds.put(OfflineIdEntry(tempId, serverId))

    override suspend fun clearOfflineIds() = offlineIds.clear()

    private fun seal(entry: QueuedMutation) =
        session.vault.seal(TABLE, entry.id, Json.encodeToString(SealedBody.serializer(), SealedBody(entry.payload, entry.label)).encodeToByteArray())

    private fun open(entry: MutationEntry): QueuedMutation? {
        val bytes = session.vault.open(TABLE, entry.id, entry.envelope) ?: return null
        val body = try {
            Json.decodeFromString(SealedBody.serializer(), bytes.decodeToString())
        } catch (_: SerializationException) {
            return null
        }
        return QueuedMutation(
            id = entry.id,
            type = entry.type,
            payload = body.payload,
            label = body.label,
            createdAt = entry.createdAt,
            attempts = entry.attempts,
            status = MutationStatus.of(entry.status),
            key = entry.key,
            error = entry.error,
        )
    }

    private companion object {
        const val TABLE = "mutations"
    }
}
