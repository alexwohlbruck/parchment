package app.parchment.services.storage

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import java.io.File

// Entities mirror AccountSchema, whose SQL creates the tables; Room checks them against it on open.

@Entity(tableName = "meta")
data class AccountMetaEntry(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "settings")
data class SettingEntry(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val id: String,
    val position: Long,
    val scheme: String,
    val role: String?,
    @ColumnInfo(name = "archived_at") val archivedAt: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val row: String,
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val position: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val row: String,
)

@Entity(tableName = "routes")
data class RouteEntity(
    @PrimaryKey val id: String,
    val position: Long,
    @ColumnInfo(name = "archived_at") val archivedAt: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val row: String,
)

@Entity(tableName = "canvases")
data class CanvasEntity(
    @PrimaryKey val id: String,
    val position: Long,
    val scheme: String,
    @ColumnInfo(name = "archived_at") val archivedAt: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val row: String,
)

@Entity(tableName = "user_layers")
data class UserLayerEntity(@PrimaryKey val id: String, val position: Long, val row: String)

@Entity(tableName = "user_layer_groups")
data class UserLayerGroupEntity(@PrimaryKey val id: String, val position: Long, val row: String)

@Entity(tableName = "documents")
data class DocumentEntry(@PrimaryKey val key: String, val row: String, @ColumnInfo(name = "fetched_at") val fetchedAt: Long)

@Entity(tableName = "sealed")
data class SealedEntry(
    @PrimaryKey val key: String,
    val envelope: ByteArray,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "list_state")
data class ListStateEntry(@PrimaryKey val list: String, @ColumnInfo(name = "fetched_at") val fetchedAt: Long)

@Entity(tableName = "mutations", indices = [Index(value = ["key"], name = "mutations_key")])
data class MutationEntry(
    @PrimaryKey(autoGenerate = true) val seq: Long? = null,
    val id: String,
    val type: String,
    val key: String?,
    val envelope: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val attempts: Int,
    val status: String,
    val error: String?,
)

@Entity(tableName = "offline_ids")
data class OfflineIdEntry(
    @PrimaryKey @ColumnInfo(name = "temp_id") val tempId: String,
    @ColumnInfo(name = "server_id") val serverId: String,
)

@Entity(tableName = "recording_points")
data class RecordingPointEntry(
    @PrimaryKey(autoGenerate = true) val seq: Long? = null,
    @ColumnInfo(name = "recorded_at") val recordedAt: Long,
    val point: ByteArray,
)

@Entity(tableName = "friends", indices = [Index(value = ["handle"], name = "friends_handle")])
data class FriendEntity(@PrimaryKey val id: String, val position: Long, val handle: String, val row: String)

@Entity(tableName = "friend_invitations")
data class FriendInvitationEntity(@PrimaryKey val id: String, val position: Long, val direction: String, val row: String)

@Dao
interface RecordingPointsDao {
    @Query("INSERT INTO recording_points (recorded_at, point) VALUES (:recordedAt, x'')")
    suspend fun reserve(recordedAt: Long): Long

    @Query("UPDATE recording_points SET point = :point WHERE seq = :seq")
    suspend fun seal(seq: Long, point: ByteArray)

    @Query("DELETE FROM recording_points WHERE recorded_at < :cutoff")
    suspend fun dropBefore(cutoff: Long): Int

    @Query("DELETE FROM recording_points WHERE seq NOT IN (SELECT seq FROM recording_points ORDER BY seq DESC LIMIT :keep)")
    suspend fun keepNewest(keep: Int): Int

    @Query("SELECT COUNT(*) FROM recording_points")
    suspend fun count(): Int

    @Query("SELECT MIN(recorded_at) FROM recording_points")
    suspend fun oldest(): Long?

    @Query("SELECT * FROM recording_points ORDER BY seq LIMIT :limit")
    suspend fun oldestRows(limit: Int): List<RecordingPointEntry>

    @Query("DELETE FROM recording_points WHERE seq <= :seq")
    suspend fun dropThrough(seq: Long)

    @Query("DELETE FROM recording_points")
    suspend fun clear()
}

@Dao
interface AccountMetaDao {
    @Query("SELECT * FROM meta")
    suspend fun all(): List<AccountMetaEntry>

    @Upsert
    suspend fun put(entries: List<AccountMetaEntry>)
}

@Dao
interface SettingsDao {
    @Query("SELECT value FROM settings WHERE key = :key")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun put(entry: SettingEntry)

    @Query("DELETE FROM settings WHERE key = :key")
    suspend fun remove(key: String)
}

@Dao
interface DocumentsDao {
    @Query("SELECT * FROM documents WHERE key = :key")
    suspend fun get(key: String): DocumentEntry?

    @Upsert
    suspend fun put(entry: DocumentEntry)

    @Query("DELETE FROM documents WHERE key = :key")
    suspend fun remove(key: String)
}

@Dao
interface SealedDao {
    @Query("SELECT * FROM sealed WHERE key = :key")
    suspend fun get(key: String): SealedEntry?

    @Upsert
    suspend fun put(entry: SealedEntry)

    @Query("DELETE FROM sealed WHERE key = :key")
    suspend fun remove(key: String)
}

@Dao
interface ListStateDao {
    @Query("SELECT fetched_at FROM list_state WHERE list = :list")
    suspend fun fetchedAt(list: String): Long?

    @Upsert
    suspend fun put(entry: ListStateEntry)
}

@Dao
interface MutationsDao {
    @Query("SELECT * FROM mutations ORDER BY seq")
    suspend fun all(): List<MutationEntry>

    @Query("INSERT INTO mutations (id, type, key, envelope, created_at, attempts, status, error) VALUES (:id, :type, :key, :envelope, :createdAt, 0, 'pending', NULL)")
    suspend fun insert(id: String, type: String, key: String?, envelope: ByteArray, createdAt: Long)

    @Query("UPDATE mutations SET envelope = :envelope, created_at = :createdAt WHERE id = :id")
    suspend fun replace(id: String, envelope: ByteArray, createdAt: Long)

    @Query("UPDATE mutations SET status = :status, attempts = :attempts, error = :error WHERE id = :id")
    suspend fun setStatus(id: String, status: String, attempts: Int, error: String?)

    @Query("UPDATE mutations SET status = 'pending' WHERE status = 'syncing'")
    suspend fun resumeSyncing()

    @Query("DELETE FROM mutations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM mutations")
    suspend fun count(): Int
}

@Dao
interface OfflineIdsDao {
    @Query("SELECT * FROM offline_ids")
    suspend fun all(): List<OfflineIdEntry>

    @Upsert
    suspend fun put(entry: OfflineIdEntry)

    @Query("DELETE FROM offline_ids")
    suspend fun clear()
}

@Database(
    version = AccountSchema.VERSION,
    exportSchema = true,
    entities = [
        AccountMetaEntry::class, SettingEntry::class, CollectionEntity::class, BookmarkEntity::class, RouteEntity::class,
        CanvasEntity::class, UserLayerEntity::class, UserLayerGroupEntity::class, DocumentEntry::class, SealedEntry::class,
        ListStateEntry::class, MutationEntry::class, OfflineIdEntry::class, RecordingPointEntry::class, FriendEntity::class,
        FriendInvitationEntity::class,
    ],
)
abstract class AccountDatabase : RoomDatabase() {
    abstract fun meta(): AccountMetaDao
    abstract fun settings(): SettingsDao
    abstract fun documents(): DocumentsDao
    abstract fun sealed(): SealedDao
    abstract fun listState(): ListStateDao
    abstract fun mutations(): MutationsDao
    abstract fun offlineIds(): OfflineIdsDao
    abstract fun recordingPoints(): RecordingPointsDao

    companion object {
        fun file(context: Context, accountId: String): File = context.getDatabasePath("account-$accountId.db")

        /** Never destructive: the queue, the offline ids and sealed values exist nowhere else. */
        fun open(context: Context, file: File): AccountDatabase {
            DatabaseFiles.prepare(file, AccountSchema.V1, AccountSchema.VERSION)
            return Room.databaseBuilder(context, AccountDatabase::class.java, file.path)
                .addMigrations(*AccountSchema.MIGRATIONS)
                .build()
        }
    }
}
