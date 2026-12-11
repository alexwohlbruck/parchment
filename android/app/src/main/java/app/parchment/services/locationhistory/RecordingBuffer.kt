package app.parchment.services.locationhistory

import androidx.room.withTransaction
import app.parchment.lib.locationhistory.RecordingUpload
import app.parchment.services.storage.AccountDatabase
import app.parchment.services.storage.LocalVault
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** A batch of the oldest points and the last one's `seq`, which [RecordingBuffer.drop] takes it up to. */
class RecordingBatch(val through: Long, val features: List<JsonObject>)

/** `recording_points`: kept points as Overland features, each sealed by the account's vault, until a batch takes them. */
class RecordingBuffer(private val database: AccountDatabase, private val vault: LocalVault) {
    private val dao = database.recordingPoints()

    /** One transaction per delivery. Returns how many old points retention dropped. */
    suspend fun append(points: List<Pair<Instant, JsonObject>>, now: Instant = Instant.now()): Int {
        if (points.isEmpty()) return 0
        return database.withTransaction {
            for ((recordedAt, feature) in points) {
                val seq = dao.reserve(recordedAt.toEpochMilli())
                dao.seal(seq, vault.seal(TABLE, seq.toString(), feature.toString().encodeToByteArray()))
            }
            dao.dropBefore(now.minus(Duration.ofDays(RecordingUpload.RETENTION_DAYS)).toEpochMilli()) + dao.keepNewest(RecordingUpload.RETENTION_POINTS)
        }
    }

    suspend fun count() = dao.count()

    suspend fun oldest(): Instant? = dao.oldest()?.let(Instant::ofEpochMilli)

    /**
     * Up to 500 of the oldest points. The caller queues them, then drops them: a crash in between sends the batch twice,
     * which Dawarich ignores. Rows that won't open are skipped.
     */
    suspend fun oldestBatch(limit: Int = RecordingUpload.BATCH_SIZE): RecordingBatch? {
        val rows = dao.oldestRows(limit)
        val last = rows.lastOrNull()?.seq ?: return null
        val features = rows.mapNotNull { row ->
            val bytes = vault.open(TABLE, row.seq.toString(), row.point) ?: return@mapNotNull null
            runCatching { Json.parseToJsonElement(bytes.decodeToString()) as? JsonObject }.getOrNull()
        }
        return RecordingBatch(last, features)
    }

    suspend fun drop(through: Long) = dao.dropThrough(through)

    suspend fun clear() = dao.clear()

    private companion object {
        const val TABLE = "recording_points"
    }
}
