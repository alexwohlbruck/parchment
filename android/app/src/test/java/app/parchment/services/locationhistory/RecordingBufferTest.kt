package app.parchment.services.locationhistory

import android.database.sqlite.SQLiteDatabase
import org.robolectric.RuntimeEnvironment
import app.parchment.services.storage.AccountDatabase
import app.parchment.services.storage.LocalVault
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The buffer seals every point and gives them back oldest first. */
@RunWith(RobolectricTestRunner::class)
class RecordingBufferTest {
    private val context: android.content.Context = RuntimeEnvironment.getApplication()
    private val file = context.getDatabasePath("account-recording.db")
    private lateinit var database: AccountDatabase
    private lateinit var buffer: RecordingBuffer
    private val now = Instant.ofEpochSecond(1_800_000_000)

    @Before
    fun open() {
        file.delete()
        database = AccountDatabase.open(context, file)
        buffer = RecordingBuffer(database, LocalVault("a", ByteArray(32) { 7 }))
    }

    @After
    fun close() = database.close()

    @Test
    fun `seals points and batches the oldest first`() = runBlocking {
        buffer.append((0..2).map { n -> now.plusSeconds(n.toLong()) to buildJsonObject { put("n", n); put("lat", 35.22709) } }, now)
        val raw = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT point FROM recording_points", null).use { c -> buildList { while (c.moveToNext()) add(String(c.getBlob(0), Charsets.ISO_8859_1)) } }
        }
        assertFalse(raw.any { "35.22709" in it })
        val batch = buffer.oldestBatch(limit = 2)!!
        assertEquals(listOf(JsonPrimitive(0), JsonPrimitive(1)), batch.features.map { it["n"] })
        buffer.drop(batch.through)
        assertEquals(1, buffer.count())
    }

    @Test
    fun `drops points past fourteen days`() = runBlocking {
        val dropped = buffer.append(listOf(now.minus(Duration.ofDays(15)) to buildJsonObject {}, now to buildJsonObject {}), now)
        assertEquals(1, dropped)
        assertEquals(1, buffer.count())
    }
}
