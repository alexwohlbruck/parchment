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

@Entity(tableName = "meta")
data class DeviceMetaEntry(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "server_documents", primaryKeys = ["server", "key"])
data class ServerDocumentEntry(
    val server: String,
    val key: String,
    val row: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
    @ColumnInfo(name = "schema_version") val schemaVersion: Int,
    @ColumnInfo(name = "app_version") val appVersion: String,
)

@Dao
interface ServerDocumentsDao {
    @Query("SELECT * FROM server_documents WHERE server = :server AND key = :key")
    suspend fun get(server: String, key: String): ServerDocumentEntry?

    @Upsert
    suspend fun put(entry: ServerDocumentEntry)
}

@Entity(tableName = "offline_regions", indices = [Index(value = ["server"], name = "offline_regions_server")])
data class OfflineRegionEntry(
    @PrimaryKey val id: String,
    val server: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    val row: String,
)

@Dao
interface OfflineRegionDao {
    @Query("SELECT * FROM offline_regions ORDER BY created_at")
    suspend fun all(): List<OfflineRegionEntry>

    @Query("SELECT * FROM offline_regions WHERE id = :id")
    suspend fun get(id: String): OfflineRegionEntry?

    @Upsert
    suspend fun put(entry: OfflineRegionEntry)

    @Query("DELETE FROM offline_regions WHERE id = :id")
    suspend fun remove(id: String)
}

@Database(
    version = DeviceSchema.VERSION,
    exportSchema = true,
    entities = [DeviceMetaEntry::class, ServerDocumentEntry::class, OfflineRegionEntry::class],
)
abstract class DeviceDatabase : RoomDatabase() {
    abstract fun serverDocuments(): ServerDocumentsDao

    abstract fun offlineRegions(): OfflineRegionDao

    companion object {
        const val FILE_NAME = "device.db"

        /** Saved areas live here, so every version migrates rather than starting over. */
        fun open(context: Context, file: java.io.File = context.getDatabasePath(FILE_NAME)): DeviceDatabase {
            DatabaseFiles.prepare(file, DeviceSchema.V1, DeviceSchema.VERSION)
            return Room.databaseBuilder(context, DeviceDatabase::class.java, file.path)
                .addMigrations(*DeviceSchema.MIGRATIONS)
                .build()
        }
    }
}
