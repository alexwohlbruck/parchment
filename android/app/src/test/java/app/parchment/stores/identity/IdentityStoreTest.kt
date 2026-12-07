package app.parchment.stores.identity

import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.RecoveryWords
import app.parchment.services.auth.AuthService
import app.parchment.services.auth.PasskeyService
import app.parchment.services.identity.IdentityService
import app.parchment.services.identity.KeysAlreadyRegisteredException
import app.parchment.services.identity.PasskeySlotService
import app.parchment.services.identity.PersonalBlobService
import app.parchment.services.identity.SeedStorage
import app.parchment.services.identity.StaleKeysException
import app.parchment.services.storage.Account
import app.parchment.services.storage.AccountDatabase
import app.parchment.services.storage.AccountDatabases
import app.parchment.services.storage.AccountScope
import app.parchment.services.storage.DatabaseFiles
import app.parchment.services.storage.SecureStorage
import app.parchment.services.storage.SecureStore
import app.parchment.services.storage.TokenCipher
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The identity states and reconciliation against a fake server, over a real account database. */
@RunWith(RobolectricTestRunner::class)
class IdentityStoreTest {
    private val context = RuntimeEnvironment.getApplication()

    /** What the fake server holds. */
    private var signingKey: String? = null
    private var encryptionKey: String? = null
    private var wrapSecret = Base64Text.encode(ByteArray(32) { 1 })
    private var registerStatus = 204
    private var blobStatus = 204
    private val requests = mutableListOf<String>()

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requests += "${request.method} $path"
                return when {
                    path == "/users/me/identity" -> json(
                        """{"handle":"ana@localhost","signingKey":${signingKey.quoted()},"encryptionKey":${encryptionKey.quoted()},"kmVersion":3,"domain":"localhost"}""",
                    )
                    path == "/users/me/keys" -> {
                        if (registerStatus == 204) {
                            val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
                            signingKey = body["signingKey"]!!.jsonPrimitive.content
                            encryptionKey = body["encryptionKey"]!!.jsonPrimitive.content
                        }
                        MockResponse(code = registerStatus)
                    }
                    path.endsWith("/wrap-secret") -> json("""{"secret":"$wrapSecret"}""")
                    path == "/users/me/wrapped-keys" -> json("""{"slots":[]}""")
                    path.startsWith("/users/me/blobs/") -> MockResponse(code = blobStatus)
                    else -> MockResponse(code = 404)
                }
            }
        }
        start()
    }
    private val url = server.url("/").toString().trimEnd('/')
    private val api = ApiClient(url) { "token" }
    private val values = mutableMapOf<String, String>()
    private val secrets = SecureStore(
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
    private val service = IdentityService(api)
    private val blobs = PersonalBlobService(api, service)
    private val words = RecoveryWords(File("src/main/assets/bip39-english.txt").readLines().filter { it.isNotBlank() })
    private val store = IdentityStore(
        service,
        SeedStorage(secrets, { "device-1234" }, service::wrapSecret),
        PasskeySlotService(AuthService(api, PasskeyService()), service),
        blobs,
        words = { words },
        clock = { 1_000L },
    )
    private val accounts = AccountScope(
        object : AccountDatabases {
            override fun open(account: Account) = AccountDatabase.open(context, AccountDatabase.file(context, account.id))
            override fun delete(account: Account) = DatabaseFiles.delete(AccountDatabase.file(context, account.id))
        },
        secrets,
    ).also { it.register(store) }
    private val account = Account(url, "user-1")
    private val seed = ByteArray(32) { (it + 11).toByte() }
    private val keys = KeyDerivation.allKeys(seed)

    @After
    fun stop() = server.close()

    private fun json(body: String) = MockResponse(code = 200, body = body, headers = okhttp3.Headers.headersOf("Content-Type", "application/json"))

    private fun String?.quoted() = this?.let { "\"$it\"" } ?: "null"

    private suspend fun open() {
        accounts.open(account)
        store.refresh()
    }

    private val status get() = store.state.value.status

    @Test
    fun `no seed and no server keys needs setup, and setup registers, stores and is ready`() = runBlocking {
        open()
        assertEquals(IdentityStatus.NeedsSetup, status)
        store.startSetup()
        assertEquals(24, store.pending!!.words.size)
        store.completeSetup(checked = false)
        assertEquals(IdentityStatus.Ready, status)
        assertEquals(signingKey, store.state.value.localSigningKey)
        assertTrue(store.state.value.reminderDue(2_000L))
        store.snoozeReminder()
        assertFalse(store.state.value.reminderDue(2_000L))
    }

    @Test
    fun `setup refuses when the account already has keys`() = runBlocking {
        open()
        store.startSetup()
        registerStatus = 409
        try {
            store.completeSetup(checked = true)
            fail("Expected a 409")
        } catch (_: KeysAlreadyRegisteredException) {
        }
        assertNull(store.seedForReading())
    }

    @Test
    fun `server keys without a seed need a restore, and the words restore them`() = runBlocking {
        signingKey = Base64Text.encode(keys.signing.publicKey)
        encryptionKey = Base64Text.encode(keys.encryption.publicKey)
        open()
        assertEquals(IdentityStatus.NeedsRestore, status)

        val other = words.fromSeed(ByteArray(32) { 2 }).joinToString(" ")
        assertEquals(RestoreProblem.Mismatch, store.restoreFromWords(other).problem)
        assertEquals(RestoreProblem.WordCount, store.restoreFromWords("abandon ability").problem)

        val pasted = words.fromSeed(seed).mapIndexed { i, w -> "${i + 1}. $w" }.joinToString("\n")
        assertTrue(store.restoreFromWords(pasted).success)
        assertEquals(IdentityStatus.Ready, status)
        assertTrue(store.state.value.wordsSaved)
    }

    @Test
    fun `a seed with keys the server lacks registers them`() = runBlocking {
        SeedStorage(secrets, { "device-1234" }, service::wrapSecret).store(account, seed)
        open()
        assertEquals(IdentityStatus.Ready, status)
        assertEquals(Base64Text.encode(keys.signing.publicKey), signingKey)
        assertTrue("PUT /users/me/keys" in requests)
    }

    @Test
    fun `different server keys are out of sync, never overwritten, and refuse writes`() = runBlocking {
        SeedStorage(secrets, { "device-1234" }, service::wrapSecret).store(account, seed)
        val rotated = KeyDerivation.allKeys(ByteArray(32) { 4 })
        signingKey = Base64Text.encode(rotated.signing.publicKey)
        encryptionKey = Base64Text.encode(rotated.encryption.publicKey)
        open()
        assertEquals(IdentityStatus.OutOfSync, status)
        assertFalse("PUT /users/me/keys" in requests)
        assertTrue(store.seedForReading() != null)
        try {
            store.seedForWriting()
            fail("Expected stale keys")
        } catch (_: StaleKeysException) {
        }
    }

    @Test
    fun `a rotated wrap secret revokes the seed at the next online launch`() = runBlocking {
        signingKey = Base64Text.encode(keys.signing.publicKey)
        encryptionKey = Base64Text.encode(keys.encryption.publicKey)
        SeedStorage(secrets, { "device-1234" }, service::wrapSecret).store(account, seed)
        accounts.open(account)
        assertTrue(store.seedForReading() != null)
        wrapSecret = Base64Text.encode(ByteArray(32) { 7 })
        store.refresh()
        assertEquals(IdentityStatus.NeedsRestore, status)
        assertNull(store.seedForReading())
    }

    @Test
    fun `personal blob saves check the key version once and report a 409 as stale`() = runBlocking {
        signingKey = Base64Text.encode(keys.signing.publicKey)
        encryptionKey = Base64Text.encode(keys.encryption.publicKey)
        blobs.save(url, "user-1", seed, "recent-places", JsonPrimitive("x"))
        blobs.save(url, "user-1", seed, "recent-places", JsonPrimitive("y"))
        assertEquals(1, requests.count { it == "GET /users/me/identity" })
        blobStatus = 409
        try {
            blobs.save(url, "user-1", seed, "recent-places", JsonPrimitive("z"))
            fail("Expected stale keys")
        } catch (_: StaleKeysException) {
        }
        blobStatus = 204
        assertNull(blobs.load(url, "user-1", seed, "recent-places"))
    }
}
