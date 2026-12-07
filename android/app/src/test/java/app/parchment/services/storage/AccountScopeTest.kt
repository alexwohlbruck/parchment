package app.parchment.services.storage

import app.parchment.services.sync.MutationRepository
import app.parchment.services.sync.MutationStatus
import app.parchment.services.sync.QueuedMutation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountScopeTest {
    private val secretValues = MemorySecrets()
    private val secrets = memorySecureStore(secretValues)
    private val scope = AccountScope(TestAccountDatabases(), secrets, clock = { 42L })
    private val account = Account("http://localhost:5000", "user-1")

    private class RecordingStore(private val name: String, private val log: MutableList<String>) : AccountScoped {
        override suspend fun open(account: AccountSession) {
            log += "open $name"
        }
        override fun close() {
            log += "close $name"
        }
    }

    @Test
    fun `opening writes meta and opens stores in registration order`() = runBlocking {
        val log = mutableListOf<String>()
        scope.register(RecordingStore("layers", log), RecordingStore("places", log))
        val session = scope.open(account)!!
        assertEquals(
            mapOf("account_id" to account.id, "server" to account.server, "user_id" to "user-1", "created_at" to "42"),
            session.database.meta().all().associate { it.key to it.value },
        )
        assertSame(session, scope.open(account))
        scope.close()
        assertEquals(listOf("open layers", "open places", "close layers", "close places"), log)
        assertNull(scope.current.value)
    }

    @Test
    fun `an answer that resolves after close doesn't land`() = runBlocking {
        scope.open(account)
        val answer = CompletableDeferred<String>()
        val fetch = async { scope.guarded { answer.await() } }
        yield()
        scope.close()
        answer.complete("for the old account")
        assertNull(fetch.await())
        assertEquals("fresh", scope.open(account).let { scope.guarded { "fresh" } })
    }

    @Test
    fun `wiping deletes the database files and every account secret`() = runBlocking {
        val session = scope.open(account)!!
        session.sealed.put("blob:recent-places", "Fixture Bakery".encodeToByteArray())
        AccountSecrets.all(account.id).forEach { secrets.write(it, "x") }
        val file = AccountDatabase.file(context, account.id)
        assertTrue(file.exists())

        scope.wipe(account)
        assertFalse(file.exists())
        assertFalse(java.io.File(file.path + "-wal").exists())
        assertTrue(secretValues.values.isEmpty())
        assertNull(scope.current.value)
    }

    @Test
    fun `closing keeps everything for reopening`() = runBlocking {
        scope.open(account)!!.database.settings().put(SettingEntry("k", "v"))
        scope.close()
        assertEquals("v", scope.open(account)!!.database.settings().get("k"))
    }

    @Test
    fun `sealed values and queue entries are unreadable on disk and drop when the vault key goes`() = runBlocking {
        val session = scope.open(account)!!
        session.sealed.put("blob:recent-places", "Fixture Bakery".encodeToByteArray())
        val queue = MutationRepository(session)
        queue.insert(QueuedMutation("m1", "debug:echo", JsonPrimitive("Fixture Bakery"), "Fixture Bakery", 1))
        queue.setStatus(QueuedMutation("m1", "debug:echo", JsonPrimitive(""), "", 1, attempts = 1, status = MutationStatus.Syncing))
        scope.close()

        val bytes = AccountDatabase.file(context, account.id).readBytes() +
            (java.io.File(AccountDatabase.file(context, account.id).path + "-wal").takeIf { it.exists() }?.readBytes() ?: ByteArray(0))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("Fixture Bakery"))

        val reopened = scope.open(account)!!
        assertArrayEquals("Fixture Bakery".encodeToByteArray(), reopened.sealed.get("blob:recent-places"))
        val loaded = MutationRepository(reopened).load().single()
        assertEquals(MutationStatus.Pending, loaded.status)
        assertEquals("Fixture Bakery", loaded.label)
        scope.close()

        secrets.remove(AccountSecrets.vault(account.id))
        val rekeyed = scope.open(account)!!
        assertNull(rekeyed.sealed.get("blob:recent-places"))
        assertTrue(MutationRepository(rekeyed).load().isEmpty())
        assertNull(rekeyed.database.sealed().get("blob:recent-places"))
        assertEquals(0, rekeyed.database.mutations().count())
    }
}
