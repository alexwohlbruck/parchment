package app.parchment.services.offline

import app.parchment.services.storage.OfflineRegionDao
import app.parchment.services.storage.OfflineRegionEntry
import app.parchment.types.OfflineRegion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** The device table of saved areas. A row keeps fields this build doesn't know, so an older build never drops a newer one's. */
class OfflineRegionRepository(private val dao: () -> OfflineRegionDao) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    suspend fun all(): List<OfflineRegion> = dao().all().mapNotNull { runCatching { json.decodeFromString<OfflineRegion>(it.row) }.getOrNull() }

    suspend fun save(region: OfflineRegion) {
        val encoded = json.encodeToJsonElement(OfflineRegion.serializer(), region).jsonObject
        val stored = dao().get(region.id)?.row?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val known = OfflineRegion.serializer().descriptor.let { d -> (0 until d.elementsCount).map(d::getElementName).toSet() }
        val row = JsonObject(stored.orEmpty().filterKeys { it !in known } + encoded)
        dao().put(OfflineRegionEntry(region.id, region.server, region.createdAt, row.toString()))
    }

    suspend fun remove(id: String) = dao().remove(id)
}
