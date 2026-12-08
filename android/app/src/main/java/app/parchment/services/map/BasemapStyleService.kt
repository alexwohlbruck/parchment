package app.parchment.services.map

import app.parchment.lib.api.ServerPreset
import app.parchment.lib.mapstyle.LayerGroups
import app.parchment.lib.mapstyle.MapControls
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.lib.mapstyle.StyleManifest
import app.parchment.lib.mapstyle.resolvePlaceholders
import app.parchment.lib.mapstyle.skyFogColor
import app.parchment.lib.mapstyle.withDeckTiles
import app.parchment.lib.mapstyle.withProjection
import app.parchment.lib.transit.portolan.PortolanLayers
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val STYLES_PATH = "styles/v1"
private const val PORTOLAN_LAYERS = "portolan-layers.json"

/**
 * A style ready for the engine, the layer groups its toggles switch, the sources its other toggles add,
 * and its `sky.fog-color` as an ARGB colour int. [deckPieces] is whether its detail tiles carry the bridge decks.
 * [overlays] is each template layer's draw-ready configuration for the app's flavor, keyed by template id,
 * with the template placeholders still in it.
 */
class BasemapStyle(
    val json: String,
    val layerGroups: LayerGroups,
    val controls: MapControls,
    val fogColor: Int?,
    val deckPieces: Boolean,
    val overlays: Map<String, JsonObject> = emptyMap(),
    /** The transit network's layers for this variant (15e); null when the export predates them. */
    val portolan: PortolanLayers? = null,
)

/**
 * The web's exported basemap styles (`web/scripts/export-map-styles.ts`): the copy refreshed
 * from the web origin when it has every file a variant needs, otherwise the bundled one.
 */
class BasemapStyleService(
    private val bundle: WebFiles,
    private val cache: StyleCache,
    private val http: OkHttpClient,
    private val webOrigin: (server: String) -> String = ServerPreset::webOriginFor,
) : WebFiles {
    private val refreshing = Mutex()
    private val bundledManifest by lazy {
        bundle.find("$STYLES_PATH/manifest.json")?.let { file -> file.open().use { StyleManifest.parse(it.reader().readText()) } }
            ?: error("The app was built without its basemap styles")
    }

    /** A styles file from the cache, else the bundle; any other web file from the bundle. */
    override fun find(path: String): WebFile? {
        val name = path.removePrefix("$STYLES_PATH/")
        val cached = if (name != path && '/' !in name) cache.file(name)?.toWebFile() else null
        return cached ?: bundle.find(path)
    }

    /** Each map style's proper name, by id, in the export's order. */
    val styleNames: Map<String, String>
        get() = cache.manifest()?.styleNames?.takeIf { it.isNotEmpty() } ?: bundledManifest.styleNames

    /** A data file the export bundles beside the styles, such as `settings-index.json`; null when the bundle lacks it. */
    fun bundledDataFile(name: String): String? =
        bundledManifest.files[name]?.let { file -> bundle.find("$STYLES_PATH/$file") }?.open()?.use { it.reader().readText() }

    /** The style for [variant]; with [decks], its detail tiles ask for the bridge decks. */
    suspend fun load(variant: MapStyleVariant, server: String, projection: MapProjection, decks: Boolean = false): BasemapStyle =
        withContext(Dispatchers.IO) {
            val manifest = manifestFor(variant)
            val style = read(manifest.styleFile(variant)!!)
            val controls = MapControls.parse(resolvePlaceholders(read(manifest.controlsFile!!), server, webOrigin(server)))
            val resolved = withProjection(resolvePlaceholders(style, server, webOrigin(server)), projection)
            val deckPieces = decks && controls.decks != null
            BasemapStyle(
                json = controls.decks?.let { withDeckTiles(resolved, it, deckPieces) } ?: resolved,
                fogColor = skyFogColor(style),
                layerGroups = LayerGroups.parse(read(manifest.layerGroupsFile!!)),
                controls = controls,
                deckPieces = deckPieces,
                overlays = manifest.overlaysFile?.let { parseOverlays(read(it), if (variant.dark) "dark" else "light") }.orEmpty(),
                portolan = portolanLayers(manifest)?.let { PortolanLayers.parse(it, variant.key) },
            )
        }

    /**
     * Fetches the web origin's manifest and any files [variant] and its other flavor need that the device lacks, for
     * the next [load], so a theme switch never pairs a refreshed flavor with a bundled one from another export.
     * Leaves the cache as it was when anything fails, or the origin has no styles.
     */
    suspend fun refresh(variant: MapStyleVariant, server: String) = withContext(Dispatchers.IO) {
        refreshing.withLock {
            val base = "${webOrigin(server)}/$STYLES_PATH"
            val cachedText = cache.manifestText()
            val etag = cache.etag().takeIf { cachedText != null }
            val request = Request.Builder().url("$base/manifest.json")
                .apply { if (etag != null) header("If-None-Match", etag) }
                .build()
            val (text, newEtag) = try {
                http.newCall(request).execute().use { response ->
                    when {
                        response.code == 304 && cachedText != null -> cachedText to etag
                        response.isSuccessful -> response.body.string() to response.header("ETag")
                        else -> return@withContext
                    }
                }
            } catch (_: IOException) {
                return@withContext
            }
            val manifest = StyleManifest.parse(text) ?: return@withContext
            val needed = listOf(variant, variant.copy(dark = !variant.dark)).distinctBy { it.key }
                .map { manifest.filesFor(it) ?: return@withContext }.flatten().distinct()
            try {
                for (name in needed.filter { find("$STYLES_PATH/$it") == null }) download("$base/$name", name)
                cache.commit(text, newEtag)
            } catch (_: IOException) {
            }
        }
    }

    private fun download(url: String, name: String) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            // A missing file comes back as the web app's index page, not a 404.
            if (!response.isSuccessful || response.body.contentType()?.subtype == "html") {
                throw IOException("Couldn't download $name: HTTP ${response.code}")
            }
            cache.put(name) { out -> response.body.byteStream().copyTo(out) }
        }
    }

    /** The cached manifest when every file the variant needs is on the device, else the bundled one. */
    private fun manifestFor(variant: MapStyleVariant): StyleManifest {
        val cached = cache.manifest()
        val complete = cached?.filesFor(variant)?.all { find("$STYLES_PATH/$it") != null } == true
        return if (complete) cached!! else bundledManifest
    }

    /** A data file the export lists under `files` (`poi-badge-colors.json`, …): the refreshed copy when the device has it, else the bundled one. */
    suspend fun dataFile(key: String): String? = withContext(Dispatchers.IO) {
        listOfNotNull(cache.manifest(), bundledManifest).firstNotNullOfOrNull { manifest ->
            manifest.files[key]?.let { find("$STYLES_PATH/$it") }
        }?.open()?.use { it.reader().readText() }
    }

    /** Every map style the current export has, as written, for the font stacks their labels name. */
    suspend fun allStyleTexts(): List<String> = withContext(Dispatchers.IO) {
        val manifest = cache.manifest()?.takeIf { cached -> cached.styles.values.all { find("$STYLES_PATH/$it") != null } } ?: bundledManifest
        manifest.styles.values.sorted().mapNotNull { name -> runCatching { read(name) }.getOrNull() }
    }

    /** Optional, so a refreshed manifest from an origin without it still serves styles: the bundle's copy stands in. */
    private fun portolanLayers(manifest: StyleManifest): String? =
        manifest.files[PORTOLAN_LAYERS]?.let { name -> find("$STYLES_PATH/$name")?.open()?.use { it.reader().readText() } }
            ?: bundledDataFile(PORTOLAN_LAYERS)

    private fun parseOverlays(text: String, flavor: String): Map<String, JsonObject> =
        Json.parseToJsonElement(text).jsonObject.mapNotNull { (templateId, flavors) ->
            ((flavors as? JsonObject)?.get(flavor) as? JsonObject)?.let { templateId to it }
        }.toMap()

    private fun read(name: String): String =
        (find("$STYLES_PATH/$name") ?: throw IOException("Missing $name")).open().use { it.reader().readText() }
}
