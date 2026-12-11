package app.parchment.services.storage

import android.database.sqlite.SQLiteDatabase
import android.util.Log
import java.io.File

/**
 * Creates a database file from its spec SQL before Room opens it, so the schema is exactly the one
 * both apps share; Room then validates its entities against it and runs later migrations.
 */
object DatabaseFiles {
    private const val TAG = "Database"

    /** Creates [file] at version 1 from [v1] when missing; deletes it first when it's newer than [latest]. */
    fun prepare(file: File, v1: List<String>, latest: Int) {
        if (file.exists()) {
            val version = userVersion(file)
            if (version != null && version <= latest) return
            Log.w(TAG, "${file.name} is at version $version, newer than $latest or unreadable; deleting it")
            delete(file)
        }
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.beginTransaction()
            try {
                v1.forEach(db::execSQL)
                db.version = 1
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    /** The database and its `-wal`, `-shm` and `-journal` files. */
    fun delete(file: File) {
        SQLiteDatabase.deleteDatabase(file)
        listOf("-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
    }

    private fun userVersion(file: File): Int? = runCatching {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
    }.getOrNull()
}
