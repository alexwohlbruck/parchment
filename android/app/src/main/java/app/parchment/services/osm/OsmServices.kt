package app.parchment.services.osm

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.api.queryString
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.notes.NoteTiles
import app.parchment.services.place.PlaceService
import app.parchment.stores.integrations.IntegrationsStore
import app.parchment.stores.notes.NotesStore
import app.parchment.types.DuplicateCandidate
import app.parchment.types.EditablePreset
import app.parchment.types.OsmEdit
import app.parchment.types.OsmElementResponse
import app.parchment.types.OsmNote
import app.parchment.types.OsmServerConfig
import app.parchment.types.Place
import app.parchment.types.PresetSearchResults
import app.parchment.types.SubmitEditInput
import app.parchment.types.SubmitEditResult
import app.parchment.types.TagUpgrade
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Canned answers in place of OpenStreetMap writes, for screenshots; see `OsmFixture`. */
interface OsmWriteFixture {
    val displayName: String
    val notes: List<OsmNote>
    fun created(lat: Double, lng: Double, text: String): OsmNote
    fun applying(action: String, text: String?, status: String?, note: OsmNote): OsmNote
    fun submitted(input: SubmitEditInput): SubmitEditResult
    val duplicates: List<DuplicateCandidate>
}

/**
 * What OSM editing needs to know about the user's OpenStreetMap account: whether it's connected, its name and avatar, and
 * the OSM server edits go to. Connecting is `OsmConnectService`'s.
 */
class OsmAccountService(private val api: ApiClient, private val selectedServer: () -> String) {
    @Volatile var fixture: OsmWriteFixture? = null

    private var serverConfig: OsmServerConfig? = null

    fun isConnected(records: List<ConfiguredIntegration>) = fixture != null || IntegrationsStore.osmDisplayName(records) != null

    fun displayName(records: List<ConfiguredIntegration>): String? =
        fixture?.displayName ?: IntegrationsStore.osmDisplayName(records)?.takeIf { it.isNotEmpty() }

    fun avatarUrl(records: List<ConfiguredIntegration>): String? = osmConfig(records)?.get("osmProfileImageUrl")?.jsonPrimitive?.contentOrNull

    /** The account's edit count, as the server last read it from OpenStreetMap (`osmChangesetCount`). */
    fun changesetCount(records: List<ConfiguredIntegration>): Long? =
        osmConfig(records)?.get("osmChangesetCount")?.jsonPrimitive?.doubleOrNull?.toLong()

    /** `GET /integrations/osm/profile` has the server re-read the account; [refreshList] then picks it up. */
    suspend fun refreshProfile(records: List<ConfiguredIntegration>, refreshList: suspend (String) -> Unit) {
        if (osmConfig(records) == null && fixture == null) return
        runCatching { api.get<kotlinx.serialization.json.JsonElement>("integrations/osm/profile") }
        refreshList(selectedServer())
    }

    private fun osmConfig(records: List<ConfiguredIntegration>) = records.firstOrNull { it.integrationId == IntegrationsStore.OSM_ACCOUNT }?.config

    companion object {
        /** The account's public profile, which the web's account menu links to. */
        fun profileUrl(displayName: String) = "https://www.openstreetmap.org/user/" + java.net.URLEncoder.encode(displayName, Charsets.UTF_8.name()).replace("+", "%20")
    }

    /** Only the hosted server's callback lands on a web origin the app claims. */
    val isConnectOffered: Boolean get() = selectedServer().trimEnd('/') == ServerPreset.Production.url

    /** `GET /osm/config`, once: the OSM server edits go to, for links and the sandbox notice. */
    suspend fun serverConfig(): OsmServerConfig? =
        serverConfig ?: runCatching { api.get<OsmServerConfig>("osm/config") }.getOrNull()?.also { serverConfig = it }

    val osmWebUrl: String get() = serverConfig?.serverUrl ?: "https://www.openstreetmap.org"
}

/** `notes.service.ts`: notes by tile, one note, and the writes on them, each landing in [NotesStore]. */
class NotesService(private val api: ApiClient, private val store: NotesStore, private val account: OsmAccountService) {
    private val fixture get() = account.fixture

    /** The notes in [bbox], fetching each tile not seen in a day; null when the box is too big to show any. */
    suspend fun notesIn(bbox: NoteTiles.Bbox): List<OsmNote>? {
        if (bbox.area > NoteTiles.MAX_AREA) return null
        fixture?.let { store.merge(it.notes) }
        val fetched = coroutineScope {
            store.unloadedTiles(bbox).mapNotNull { tile -> NoteTiles.bboxOf(tile)?.let { tile to it } }.map { (tile, box) ->
                async { tile to runCatching { api.get<List<OsmNote>>("notes?" + queryString("bbox" to NoteTiles.string(box))) }.getOrNull() }
            }.awaitAll()
        }.filter { it.second != null }
        store.loaded(fetched.map { it.first }, fetched.flatMap { it.second.orEmpty() })
        return store.notesIn(bbox)
    }

    suspend fun fetch(id: Long): OsmNote {
        fixture?.let { f -> (store.note(id) ?: f.notes.firstOrNull { it.id == id })?.let { return it } }
        return landed(api.get("notes/$id"))
    }

    suspend fun comment(id: Long, text: String) = write(id, "comment", text, "commented", null)

    suspend fun close(id: Long, text: String?) = write(id, "close", text, "closed", "closed")

    suspend fun reopen(id: Long, text: String?) = write(id, "reopen", text, "reopened", "open")

    suspend fun create(lat: Double, lng: Double, text: String, webPlaceId: String?): OsmNote {
        fixture?.let { return landed(it.created(lat, lng, text)) }
        val body = buildJsonObject {
            put("lat", lat)
            put("lng", lng)
            put("text", text)
            webPlaceId?.let { put("webPlaceId", it) }
        }
        return landed(api.post("notes", body.toString()))
    }

    private suspend fun write(id: Long, verb: String, text: String?, action: String, status: String?): OsmNote {
        fixture?.let { f -> store.note(id)?.let { return landed(f.applying(action, text, status, it)) } }
        val body = buildJsonObject { text?.let { put("text", it) } }
        return landed(api.post("notes/$id/$verb", body.toString()))
    }

    private fun landed(note: OsmNote): OsmNote = note.also { store.merge(listOf(it)) }
}

/** `quick-edit.service.ts`: presets, the live element, duplicates and the edit itself. */
class QuickEditService(private val api: ApiClient, private val account: OsmAccountService, private val places: PlaceService) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }

    suspend fun searchPresets(query: String, geometry: String?): PresetSearchResults =
        api.get("osm/presets/search?" + queryString(listOfNotNull("q" to query, geometry?.let { "geometry" to it })))

    suspend fun preset(id: String): EditablePreset = api.get("osm/presets/$id")

    suspend fun element(type: String, id: Long): OsmElementResponse = api.get("osm/element/$type/$id")

    suspend fun duplicates(lat: Double, lng: Double, presetId: String): List<DuplicateCandidate> = account.fixture?.duplicates ?: runCatching {
        api.get<Results>("osm/duplicates?" + queryString("lat" to lat.toString(), "lng" to lng.toString(), "presetId" to presetId)).results
    }.getOrDefault(emptyList())

    /** The user's pending edit of this element, whose tags replace the live ones. */
    suspend fun pendingEdit(type: String, id: Long): OsmEdit? {
        if (account.fixture != null) return null
        return runCatching { api.get<Edits>("osm/edits?" + queryString("osmType" to type, "osmId" to id.toString())).edits.firstOrNull() }.getOrNull()
    }

    /** A place found on the web (`?place=`), for the tags and type it would be added with. */
    suspend fun webPlace(placeId: String): Place? {
        val slash = placeId.indexOf('/')
        if (slash <= 0) return null
        return runCatching { places.fetch(mapOf("source" to placeId.substring(0, slash), "id" to placeId.substring(slash + 1))) }.getOrNull()
    }

    /** `POST /osm/tags/upgrades`: deprecated tags replaced, implied tags added, and a chain's tags when the name matches one. */
    suspend fun tagUpgrades(tags: Map<String, String>): TagUpgrade =
        api.post("osm/tags/upgrades", json.encodeToString(UpgradeBody.serializer(), UpgradeBody(tags)))

    suspend fun submit(input: SubmitEditInput): SubmitEditResult {
        account.fixture?.let { return it.submitted(input) }
        return api.post("osm/edits", json.encodeToString(SubmitEditInput.serializer(), input))
    }

    @Serializable private data class UpgradeBody(val tags: Map<String, String>)

    @Serializable private data class Results(val results: List<DuplicateCandidate> = emptyList())

    @Serializable private data class Edits(val edits: List<OsmEdit> = emptyList())
}
