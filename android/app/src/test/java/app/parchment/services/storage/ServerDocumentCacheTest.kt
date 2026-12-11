package app.parchment.services.storage

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServerDocumentCacheTest {
    private val database = DeviceDatabase.open(context)
    private var now = 0L

    private fun cache(appVersion: String = "1.0") = ServerDocumentCache({ database.serverDocuments() }, appVersion) { now }

    @After
    fun close() = database.close()

    @Test
    fun `entries are per normalised server and go stale by age, schema or app version`() = runBlocking {
        cache().put("HTTPS://API.parchment.app/", "parchment-category-palette", "[]")
        assertEquals(CachedDocument("[]", stale = false), cache().get("https://api.parchment.app", "parchment-category-palette"))
        assertNull(cache().get("http://localhost:5000", "parchment-category-palette"))

        now = ServerDocumentCache.DAY_MS + 1
        assertEquals(true, cache().get("https://api.parchment.app", "parchment-category-palette")?.stale)
        assertEquals(false, cache().get("https://api.parchment.app", "parchment-category-palette", maxAgeMs = null)?.stale)
        assertEquals(true, cache().get("https://api.parchment.app", "parchment-category-palette", schemaVersion = 2, maxAgeMs = null)?.stale)
        assertEquals(true, cache("1.1").get("https://api.parchment.app", "parchment-category-palette", maxAgeMs = null)?.stale)
    }
}
