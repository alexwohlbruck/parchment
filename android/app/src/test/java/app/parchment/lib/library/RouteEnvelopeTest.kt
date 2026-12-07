package app.parchment.lib.library

import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.types.SavedRoute
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteEnvelopeTest {
    private val seed = ByteArray(32) { it.toByte() }
    private val user = "u1"
    private val bodyJson = buildJsonObject {
        put("waypoints", Json.parseToJsonElement("""[{"lat":1,"lng":2,"name":"A"},{"lat":1.1,"lng":2.1}]"""))
        put("geometry", Json.parseToJsonElement("[[2,1],[2.1,1.1]]"))
        put("stats", Json.parseToJsonElement("""{"distance":1500,"duration":600,"elevationGain":40}"""))
        put("futureField", "kept")
    }

    private fun metadata(id: String, name: String?) = LibraryCrypto.sealRecord(
        SealedRecordKind.RouteMetadata,
        buildJsonObject { name?.let { put("name", it) }; put("description", "By the river") },
        seed, user, id,
    )

    @Test
    fun opensTheMetadataForEitherScheme() {
        val shareable = SavedRoute("r1", user, mode = "cycling", metadataEncrypted = metadata("r1", "Greenway"), body = bodyJson)
        val hydrated = hydrateRoute(shareable, seed, user)
        assertEquals("Greenway", hydrated.name)
        assertEquals("By the river", hydrated.description)
        assertEquals(bodyJson, hydrated.body)
    }

    @Test
    fun opensThePrivateBodyKeepingUnknownFields() {
        val sealed = LibraryCrypto.sealRecord(SealedRecordKind.RouteBody, bodyJson, seed, user, "r2")
        val private = SavedRoute("r2", user, scheme = "user-e2ee", metadataEncrypted = metadata("r2", "Secret loop"), bodyEncrypted = sealed)
        val hydrated = hydrateRoute(private, seed, user)
        assertEquals("Secret loop", hydrated.name)
        assertEquals(JsonPrimitive("kept"), hydrated.body!!["futureField"])
        assertEquals(1500.0, routeStats(hydrated).distance, 0.0)
        assertEquals(40.0, routeStats(hydrated).elevationGain!!, 0.0)
    }

    @Test
    fun aShareableBodyIsNeverDecrypted() {
        val sealed = LibraryCrypto.sealRecord(SealedRecordKind.RouteBody, bodyJson, seed, user, "r3")
        val shareable = SavedRoute("r3", user, metadataEncrypted = metadata("r3", "x"), bodyEncrypted = sealed)
        assertNull(hydrateRoute(shareable, seed, user).body)
    }

    @Test
    fun withoutTheIdentityTheFieldsStayEmpty() {
        val private = SavedRoute("r4", user, scheme = "user-e2ee", metadataEncrypted = metadata("r4", "Secret"), bodyEncrypted = LibraryCrypto.sealRecord(SealedRecordKind.RouteBody, bodyJson, seed, user, "r4"))
        val hydrated = hydrateRoute(private, null, user)
        assertNull(hydrated.name)
        assertNull(hydrated.body)
        assertNull(hydrateRoute(private, ByteArray(32), user).name)
    }

    @Test
    fun fallsBackToTheBodyName() {
        val named = buildJsonObject { bodyJson.forEach { (k, v) -> put(k, v) }; put("name", "Ask's route") }
        val route = SavedRoute("r5", user, metadataEncrypted = metadata("r5", null), body = named)
        assertEquals("Ask's route", hydrateRoute(route, seed, user).name)
        assertEquals("Ask's route", hydrateRoute(route.copy(metadataEncrypted = null), null, null).name)
    }

    @Test
    fun persistenceDropsTheDecryptedParts() {
        val sealed = LibraryCrypto.sealRecord(SealedRecordKind.RouteBody, bodyJson, seed, user, "r6")
        val private = hydrateRoute(SavedRoute("r6", user, scheme = "user-e2ee", metadataEncrypted = metadata("r6", "Secret"), bodyEncrypted = sealed), seed, user)
        val written = Json.encodeToJsonElement(SavedRoute.serializer(), persistableRoute(private)).jsonObject
        assertEquals(null, written["body"]?.takeIf { it != kotlinx.serialization.json.JsonNull })
        assertEquals(null, written["name"])
        assertEquals(sealed, (written["bodyEncrypted"] as JsonPrimitive).content)
        val shareable = SavedRoute("r7", user, body = bodyJson)
        assertEquals(bodyJson, persistableRoute(shareable).body)
    }

    @Test
    fun sortsByDistanceFromTheRowOrTheBody() {
        val short = SavedRoute("a", distance = 500.0)
        val long = SavedRoute("b", body = bodyJson)
        val unknown = SavedRoute("c")
        assertEquals(listOf("c", "a", "b"), sortItems(listOf(long, short, unknown), routeComparator(LibrarySortField.Distance), SortOrder.Asc).map { it.id })
        assertEquals(LibrarySort(LibrarySortField.Distance, SortOrder.Desc), nextSort(LibrarySort(LibrarySortField.UpdatedAt, SortOrder.Desc), LibrarySortField.Distance))
    }
}
