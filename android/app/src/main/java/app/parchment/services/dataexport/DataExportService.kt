package app.parchment.services.dataexport

import app.parchment.lib.api.ApiClient
import app.parchment.lib.dataexport.ExportIssue
import app.parchment.lib.dataexport.ExportModule
import app.parchment.lib.dataexport.exportAccount
import app.parchment.lib.dataexport.exportBookmark
import app.parchment.lib.dataexport.exportCanvas
import app.parchment.lib.dataexport.exportCollection
import app.parchment.lib.dataexport.exportIntegration
import app.parchment.lib.dataexport.exportRoute
import app.parchment.lib.dataexport.isCanvasLocked
import app.parchment.lib.dataexport.isNameLocked
import app.parchment.lib.dataexport.isPrivateRecord
import app.parchment.lib.integrations.IntegrationConfigEnvelope
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.recents.toJson
import app.parchment.services.friends.LocationShareService
import app.parchment.services.preferences.PreferencesService
import app.parchment.stores.AuthStore
import app.parchment.stores.library.BookmarksStore
import app.parchment.stores.library.CanvasesStore
import app.parchment.stores.library.CollectionsStore
import app.parchment.stores.library.PrivatePointsStore
import app.parchment.stores.library.RoutesStore
import app.parchment.stores.recents.RecentsStore
import app.parchment.types.CollectionScheme
import app.parchment.types.PermissionId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The web's `useDataExport` collectors: the user's data gathered module by module, decrypting on this device. */
class DataExportService(
    private val api: ApiClient,
    private val auth: AuthStore,
    private val collections: CollectionsStore,
    private val bookmarks: BookmarksStore,
    private val points: PrivatePointsStore,
    private val canvases: CanvasesStore,
    private val routes: RoutesStore,
    private val recents: RecentsStore,
    private val seed: () -> ByteArray?,
) {
    class Unavailable : Exception("Module unavailable")

    /** Each module's document data, the modules that failed, and what this device couldn't open. */
    data class Result(val data: Map<ExportModule, JsonElement>, val failed: List<ExportModule>, val issues: List<ExportIssue>)

    suspend fun collect(modules: List<ExportModule>): Result {
        val userId = auth.me.value?.id ?: return Result(emptyMap(), modules, emptyList())
        val data = linkedMapOf<ExportModule, JsonElement>()
        val failed = mutableListOf<ExportModule>()
        val issues = mutableListOf<ExportIssue>()
        for (module in modules) {
            try {
                data[module] = collect(module, userId, issues::add)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed += module
            }
        }
        return Result(data, failed, issues)
    }

    private suspend fun collect(module: ExportModule, userId: String, report: (ExportIssue) -> Unit): JsonElement = when (module) {
        ExportModule.Library -> library(userId, report)
        ExportModule.Routes -> savedRoutes(userId, report)
        ExportModule.Vehicles -> field("vehicles", api.get<JsonObject>("vehicles/"))
        ExportModule.Preferences -> PreferencesService(api).fetch() ?: throw Unavailable()
        ExportModule.History -> history()
        ExportModule.Friends -> friends()
        ExportModule.Integrations -> integrations(userId)
        ExportModule.OsmEdits -> field("edits", api.get<JsonObject>("osm/edits/history"))
        ExportModule.Account -> exportAccount(auth.me.value ?: throw Unavailable())
    }

    private fun field(key: String, response: JsonObject) = JsonObject(mapOf(key to (response[key] ?: throw Unavailable())))

    /** Reports what this device can't decrypt and says whether the record can be exported. */
    private fun readable(kind: ExportIssue.Kind, id: String, locked: Boolean, metadataEncrypted: String?, name: String?, report: (ExportIssue) -> Unit): Boolean {
        if (locked || isNameLocked(metadataEncrypted, name)) {
            report(ExportIssue(kind, id, if (locked) ExportIssue.Reason.Locked else ExportIssue.Reason.NameLocked))
        }
        return !locked
    }

    private suspend fun library(userId: String, report: (ExportIssue) -> Unit): JsonObject {
        coroutineScope {
            listOf(async { collections.refresh() }, async { bookmarks.refresh() }, async { canvases.refresh() }).forEach { it.await() }
        }
        if (collections.failed.value || canvases.failed.value || !bookmarks.loaded.value) throw Unavailable()

        val exported = collections.collections.value.filter { it.userId == userId }.mapNotNull { collection ->
            if (!readable(ExportIssue.Kind.Collection, collection.id, collection.locked, collection.metadataEncrypted, collection.name, report)) {
                return@mapNotNull null
            }
            exportCollection(collection, if (collection.isPrivate) points.load(collection) else null)
        }
        val collectionIds = exported.mapNotNull { (it["id"] as? JsonPrimitive)?.content }.toSet()
        val ownCanvases = canvases.canvases.value.filter { it.userId == userId }.mapNotNull { summary ->
            val canvas = canvases.fetch(summary.id) ?: summary
            if (!readable(ExportIssue.Kind.Canvas, canvas.id, isCanvasLocked(canvas), canvas.metadataEncrypted, canvas.name, report)) null
            else exportCanvas(canvas)
        }
        return JsonObject(
            linkedMapOf(
                "collections" to JsonArray(exported),
                "bookmarks" to JsonArray(bookmarks.bookmarks.value.filter { it.userId == userId }.map { exportBookmark(it, collectionIds) }),
                "canvases" to JsonArray(ownCanvases),
            ),
        )
    }

    private suspend fun savedRoutes(userId: String, report: (ExportIssue) -> Unit): JsonObject {
        routes.refresh()
        val exported = routes.routes.value.filter { it.userId == userId }.mapNotNull { route ->
            val body = route.body
            if (!readable(ExportIssue.Kind.Route, route.id, body == null, route.metadataEncrypted, route.name, report) || body == null) null
            else exportRoute(route, body)
        }
        return JsonObject(mapOf("routes" to JsonArray(exported)))
    }

    private suspend fun history(): JsonObject {
        recents.hydrate()
        return JsonObject(
            linkedMapOf(
                "searches" to JsonArray(recents.searches.entries.value.map { it.toJson() }),
                "places" to JsonArray(recents.places.entries.value.map { it.toJson() }),
            ),
        )
    }

    private suspend fun friends(): JsonObject = coroutineScope {
        val friends = async { (api.get<JsonObject>("friends")["friends"] as? JsonArray).orEmpty() }
        val invitations = async { (api.get<JsonObject>("friends/invitations")["invitations"] as? JsonArray).orEmpty() }
        val permissions = auth.permissions.value
        val canShare = permissions.isEmpty() || PermissionId.LOCATION_SHARING.id in permissions
        val shares = if (canShare) LocationShareService(api).configs(api.baseUrl) else emptyList()
        fun pick(row: JsonElement, mapping: List<Pair<String, String>>) =
            JsonObject(mapping.associate { (to, from) -> to to ((row as? JsonObject)?.get(from) ?: JsonNull) })
        JsonObject(
            linkedMapOf(
                "friends" to JsonArray(friends.await().map {
                    pick(it, listOf("handle" to "friendHandle", "name" to "friendName", "picture" to "friendPicture", "establishedAt" to "establishedAt", "createdAt" to "createdAt"))
                }),
                "invitations" to JsonArray(invitations.await().map { row ->
                    pick(row, listOf("fromHandle", "toHandle", "direction", "status", "createdAt", "expiresAt").map { it to it })
                }),
                "locationSharing" to JsonArray(shares.map {
                    JsonObject(linkedMapOf("friendHandle" to JsonPrimitive(it.friendHandle), "enabled" to JsonPrimitive(it.enabled), "expiresAt" to (it.expiresAt?.let(::JsonPrimitive) ?: JsonNull)))
                }),
            ),
        )
    }

    private suspend fun integrations(userId: String): JsonObject {
        val records = api.get<List<ConfiguredIntegration>>("integrations/configured")
        val seed = seed()
        return JsonObject(mapOf("integrations" to JsonArray(records.filter { it.userId == userId }.map { record ->
            exportIntegration(record, record.encryptedConfig?.let { envelope ->
                seed?.let { IntegrationConfigEnvelope.open(envelope, record.integrationId, it, userId) } ?: JsonObject(emptyMap())
            })
        })))
    }

    /** How many of the user's records in each module need their key to read. */
    suspend fun privateCounts(): Map<ExportModule, Int> {
        val userId = auth.me.value?.id ?: return emptyMap()
        val records = runCatching { api.get<List<ConfiguredIntegration>>("integrations/configured") }.getOrNull().orEmpty()
        return mapOf(
            ExportModule.Library to collections.collections.value.count { it.userId == userId && isPrivateRecord(it.scheme, it.metadataEncrypted) } +
                canvases.canvases.value.count { it.userId == userId && isPrivateRecord(it.scheme, it.metadataEncrypted) },
            ExportModule.Routes to routes.routes.value.count { it.userId == userId && isPrivateRecord(it.scheme, it.metadataEncrypted) },
            ExportModule.Integrations to records.count { it.userId == userId && it.scheme == CollectionScheme.USER_E2EE },
        )
    }
}
