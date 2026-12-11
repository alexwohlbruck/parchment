package app.parchment.lib.preferences

import app.parchment.stores.preferences.AccountSync
import app.parchment.stores.preferences.SyncedSection
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The security cases from the web's app-preferences.store.test.ts, through the shared sync helper. */
class SecurityPreferencesTest {
    private var security = RecoverySecurity()
    private val saves = mutableListOf<Map<String, JsonElement>>()
    private var scheduled: (suspend () -> Unit)? = null

    private val sync = AccountSync(
        sections = listOf(SyncedSection("app.security", { security.toJson() }, { security = recoverySecurity(it) })),
        devicePaths = { emptyList() },
        save = { saves += it },
        schedule = { scheduled = it },
    )

    private fun set(value: RecoverySecurity) {
        security = value
        sync.changed("app.security")
        runBlocking { scheduled?.let { scheduled = null; it() } }
    }

    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test
    fun `carries which recovery words were saved, and sends nothing before the account loads`() {
        set(RecoverySecurity("key-0"))
        assertTrue(saves.isEmpty())

        sync.adopt(mapOf("app.security" to json("""{"recoveryWordsSavedFor":"key-1"}""")))
        assertEquals(RecoverySecurity("key-1"), security)

        set(RecoverySecurity("key-2"))
        assertEquals(listOf(mapOf("app.security" to json("""{"recoveryWordsSavedFor":"key-2"}"""))), saves)

        set(RecoverySecurity())
        assertEquals(1, saves.size)
    }

    @Test
    fun `syncs when the reminder may next show, alongside the saved key`() {
        sync.adopt(mapOf("app.security" to json("""{"recoveryWordsRemindAfter":"2027-03-01T00:00:00.000Z"}""")))
        assertEquals(1_803_859_200_000, security.remindAfter)

        set(security.copy(wordsSavedFor = "key-1"))
        assertEquals(
            listOf(mapOf("app.security" to json("""{"recoveryWordsSavedFor":"key-1","recoveryWordsRemindAfter":"2027-03-01T00:00:00.000Z"}"""))),
            saves,
        )
    }

    @Test
    fun `reads an account that never saved its recovery words as unsaved, without writing that back`() {
        security = RecoverySecurity("local-only")
        sync.adopt(mapOf("app.security" to null))
        runBlocking { scheduled?.invoke() }
        assertEquals(RecoverySecurity(), security)
        assertTrue(saves.isEmpty())
    }
}
