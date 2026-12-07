package app.parchment.services.auth

import app.parchment.lib.api.ApiClient
import app.parchment.services.connectivity.ConnectivityService
import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeService
import app.parchment.services.realtime.RealtimeSocket
import app.parchment.services.storage.Account
import app.parchment.services.storage.AccountDatabase
import app.parchment.services.storage.AccountScope
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSecrets
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.DatabaseFiles
import app.parchment.services.storage.AccountDatabases
import app.parchment.services.storage.SecureStorage
import app.parchment.services.storage.SecureStore
import app.parchment.services.storage.TokenCipher
import app.parchment.types.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The sign-out pipeline: what it tells the server, closes and deletes, and what it keeps. */
@RunWith(RobolectricTestRunner::class)
class UserCacheServiceTest {
    private val context = RuntimeEnvironment.getApplication()
    private val server = MockWebServer().apply { start() }
    private val serverUrl = server.url("/").toString().trimEnd('/')
    private val values = mutableMapOf<String, String>()
    private val store = SecureStore(
        object : SecureStorage {
            override fun read(key: String) = values[key]
            override fun write(key: String, value: String) {
                values[key] = value
            }
            override fun remove(key: String) {
                values.remove(key)
            }
        },
        object : TokenCipher {
            override fun encrypt(plain: String) = plain
            override fun decrypt(sealed: String) = sealed
        },
    )
    private val sessions = DeviceStore(store)
    private val api = ApiClient(serverUrl, sessionToken = sessions::token)
    private val accounts = AccountScope(
        object : AccountDatabases {
            override fun open(account: Account) = AccountDatabase.open(context, AccountDatabase.file(context, account.id))
            override fun delete(account: Account) = DatabaseFiles.delete(AccountDatabase.file(context, account.id))
        },
        store,
    )
    private val cleared = mutableListOf<String>()
    private val sessionCache = object : SessionCache {
        override fun user(server: String): User? = null
        override fun permissions(server: String): Set<String>? = null
        override fun saveUser(server: String, user: User) {}
        override fun savePermissions(server: String, permissions: Set<String>) {}
        override fun clear(server: String) {
            cleared += server
        }
    }
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val realtime = RealtimeService(
        transport = { _, _ -> object : RealtimeSocket {
            override fun send(text: String) = true
            override fun close(code: Int, reason: String) {}
        } },
        mintTicket = { "t" },
        server = { null },
        events = RealtimeEvents(),
        connectivity = ConnectivityService(scope, probe = { true }),
        scope = scope,
    )
    private val service = UserCacheService(realtime, accounts, AuthService(api, PasskeyService()), sessions, sessionCache)
    private val account = Account(serverUrl, "user-1")

    @After
    fun stop() = server.close()

    @Test
    fun `signs out on the server, then wipes the account and its session cache`() = runBlocking {
        var closed = false
        accounts.register(object : AccountScoped {
            override suspend fun open(account: AccountSession) {}
            override fun close() {
                closed = true
            }
        })
        sessions.setToken(serverUrl, "session-1")
        sessions.setToken("https://other.example", "session-2")
        accounts.open(account)
        AccountSecrets.all(account.id).forEach { store.write(it, "secret") }
        server.enqueue(MockResponse(code = 204))

        service.signOut(serverUrl, "user-1", notifyServer = true)

        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("Bearer session-1", request.headers["Authorization"])
        assertTrue(closed)
        assertNull(sessions.token(serverUrl))
        assertEquals("session-2", sessions.token("https://other.example"))
        assertFalse(AccountDatabase.file(context, account.id).exists())
        assertTrue(AccountSecrets.all(account.id).none { store.read(it) != null })
        assertEquals(listOf(serverUrl), cleared)
        assertTrue(accounts.generation > 0)
    }

    @Test
    fun `after a 401 the server isn't told again, and an unreachable server can't stop it`() = runBlocking {
        sessions.setToken(serverUrl, "session-1")
        accounts.open(account)
        service.signOut(serverUrl, "user-1", notifyServer = false)
        assertEquals(0, server.requestCount)
        assertNull(accounts.current.value)

        sessions.setToken(serverUrl, "session-1")
        server.close()
        service.signOut(serverUrl, "user-1", notifyServer = true)
        assertNull(sessions.token(serverUrl))
    }
}
