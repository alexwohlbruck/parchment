package app.parchment.services.storage

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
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

@Database(version = DeviceSchema.VERSION, exportSchema = true, entities = [DeviceMetaEntry::class, ServerDocumentEntry::class])
abstract class DeviceDatabase : RoomDatabase() {
    abstract fun serverDocuments(): ServerDocumentsDao

    companion object {
        const val FILE_NAME = "device.db"

        /** All caches, so a version it can't migrate starts over empty. */
        fun open(context: Context): DeviceDatabase {
            val file = context.getDatabasePath(FILE_NAME)
            DatabaseFiles.prepare(file, DeviceSchema.V1, DeviceSchema.VERSION)
            return Room.databaseBuilder(context, DeviceDatabase::class.java, file.path)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
