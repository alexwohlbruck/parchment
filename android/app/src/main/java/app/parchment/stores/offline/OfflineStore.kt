package app.parchment.stores.offline

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.NetworkException
import app.parchment.lib.offline.KeepUntil
import app.parchment.lib.offline.LayerOptions
import app.parchment.lib.offline.OfflinePackages
import app.parchment.lib.offline.OfflineProgress
import app.parchment.lib.offline.RegionPlan
import app.parchment.lib.offline.RegionStyle
import app.parchment.lib.offline.TileMath
import app.parchment.lib.storage.normalizeServer
import app.parchment.services.connectivity.ConnectivityService
import app.parchment.services.offline.OfflineFiles
import app.parchment.services.offline.OfflineGlyphs
import app.parchment.services.offline.OfflineEngine
import app.parchment.services.offline.OfflineMapSources
import app.parchment.services.offline.OfflinePackService
import app.parchment.services.offline.OfflineRegionRepository
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineLayerOption
import app.parchment.types.OfflinePackageKind
import app.parchment.types.OfflinePackageRef
import app.parchment.types.OfflinePart
import app.parchment.types.OfflineRegion
import app.parchment.types.OfflineRegionStatus
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** What Save an area hands the store: the frame, the chosen options (basemap included) and packages, and how long to keep it. */
data class OfflineAreaInput(
    val bounds: OfflineBounds,
    val options: List<OfflineLayerOption>,
    val packages: List<OfflinePackageKind>,
    val keepUntil: String?,
    val estimatedBytes: Double,
    val glyphs: String?,
)

/** How the store reaches the platform: the background worker, the display density, the bundled glyphs. */
interface OfflinePlatform {
    val pixelRatio: Float
    fun startBackground(area: String, replace: Boolean)
    fun stopBackground(area: String)
    fun isBundled(path: String): Boolean
}

/**
 * The saved areas (`offline.store.ts`): their records, downloads, statuses, expiry and timetable refreshes.
 * Tiles live in the engine's packs, packages in files beside the region styles. Main thread.
 */
class OfflineStore(
    private val scope: CoroutineScope,
    private val repository: OfflineRegionRepository,
    private val packs: OfflinePackService,
    private val files: OfflineFiles,
    private val glyphs: OfflineGlyphs,
    private val sources: OfflineMapSources,
    private val engine: OfflineEngine,
    private val api: ApiClient,
    private val connectivity: ConnectivityService,
    private val selectedServer: StateFlow<String>,
    private val platform: OfflinePlatform,
    /** The stored settings, the selected server among them, have loaded. */
    private val awaitSettings: suspend () -> Unit = {},
) {
    private val _areas = MutableStateFlow(emptyList<OfflineRegion>())

    /** Every area on the device, whatever its server. */
    val areas: StateFlow<List<OfflineRegion>> = _areas.asStateFlow()

    private val _percents = MutableStateFlow(emptyMap<String, Int>())

    /** Each downloading area's percent, from the engine's counts. */
    val percents: StateFlow<Map<String, Int>> = _percents.asStateFlow()

    private val _freeBytes = MutableStateFlow(0L)
    val freeBytes: StateFlow<Long> = _freeBytes.asStateFlow()

    private val _readyCount = MutableStateFlow(0)

    /** Bumped when an area becomes ready, for the page's haptic. */
    val readyCount: StateFlow<Int> = _readyCount.asStateFlow()

    /** The area being pressed on the Offline maps page, while it shows (null id: none); null while the page is closed. */
    val overlay = MutableStateFlow<Overlay?>(null)

    data class Overlay(val highlighted: String? = null)

    /** Save an area's square, while that page shows. */
    val frame = MutableStateFlow<Frame?>(null)

    data class Frame(val tooLarge: Boolean = false)

    private val packageStates = HashMap<String, MutableMap<OfflinePackageKind, OfflineProgress.Package>>()
    private val planned = HashMap<String, Map<OfflinePart, Int>>()
    private val requests = HashMap<String, Job>()
    private val refreshingTimetable = mutableSetOf<String>()
    private var started = false
    private val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
    private var loaded = false
    private var reconciled = false
    private var persists = true

    /** `--offline-fixture-areas` (debug): the screenshot areas, with no packs or writes. */
    var fixture = false

    /** The selected server's areas, newest first. */
    val regions: Flow<List<OfflineRegion>> = combine(_areas, selectedServer) { areas, server -> visible(areas, server) }

    fun regionsNow(): List<OfflineRegion> = visible(_areas.value, selectedServer.value)

    private fun visible(areas: List<OfflineRegion>, server: String): List<OfflineRegion> {
        val normalized = normalizeServer(server)
        return areas.filter { fixture || it.server == normalized }.sortedByDescending { it.createdAt }
    }

    fun region(id: String): OfflineRegion? = _areas.value.firstOrNull { it.id == id }

    fun percent(region: OfflineRegion): Int =
        _percents.value[region.id] ?: if (region.total > 0) minOf(99, (region.saved + region.failed) * 100 / region.total) else 0

    /** An area with its percent, or null once it's deleted. */
    fun progressOf(id: String): Flow<Pair<OfflineRegion, Int>?> =
        combine(_areas, _percents) { areas, _ -> areas.firstOrNull { it.id == id }?.let { it to percent(it) } }

    fun refreshFreeSpace() {
        scope.launch { _freeBytes.value = withContext(Dispatchers.IO) { files.freeBytes() } }
    }

    // Lifecycle

    /** Once, at launch. */
    fun start() {
        if (started) return
        started = true
        packs.onChange = ::refresh
        packs.start()
        connectivity.onReconnected { scope.launch { resumeInterrupted() } }
        scope.launch {
            connectivity.status.collect { if (connectivity.isOffline) packs.suspendAll() }
        }
        scope.launch {
            awaitSettings()
            _areas.value = if (fixture) {
                persists = false
                OfflineFixture.areas(normalizeServer(selectedServer.value))
            } else {
                repository.all()
            }
            loaded = true
            launch { regions.collect { engine.setRegions(engineRegions(it)) } }
            removeExpired()
            reconcile()
            ready.complete(Unit)
        }
    }

    /** Once the records have loaded and the packs are reconciled. */
    suspend fun awaitReady() = ready.await()

    fun foreground() {
        scope.launch {
            removeExpired()
            resumeInterrupted()
        }
    }

    /** After both the records and the engine's packs have loaded: orphaned packs go, missing ones come back. */
    private suspend fun reconcile() {
        packs.awaitLoaded()
        if (!loaded || reconciled) return
        reconciled = true
        if (fixture) return
        val ids = _areas.value.map { it.id }.toSet()
        for (orphan in packs.areasWithPacks - ids) packs.remove(orphan)
        for (area in _areas.value) {
            packageStates[area.id] = area.packages.orEmpty().associate { ref ->
                val file = files.pkg(area.id, ref.kind)
                ref.kind to when {
                    file.exists() -> OfflineProgress.Package.Saved(file.length())
                    area.status == OfflineRegionStatus.Failed -> OfflineProgress.Package.Failed
                    else -> OfflineProgress.Package.Pending
                }
            }.toMutableMap()
            val existing = packs.parts(area.id)
            var recreated = false
            for (part in area.parts) {
                if (part !in existing && files.style(area.id, part).exists() && packs.create(area.id, part, area.bounds, platform.pixelRatio)) recreated = true
            }
            if (recreated && area.status != OfflineRegionStatus.Paused) patch(area.id) { it.copy(status = OfflineRegionStatus.Downloading) }
        }
        resumeInterrupted()
        _areas.value.forEach { refresh(it.id) }
    }

    /** Downloads a relaunch, a dropped connection or the background interrupted, then the timetables. */
    private fun resumeInterrupted() {
        if (connectivity.isOffline || !reconciled) return
        for (area in _areas.value.filter { it.status == OfflineRegionStatus.Downloading }) start(area.id, replace = false)
        refreshTimetables()
    }

    // Actions

    suspend fun create(input: OfflineAreaInput, name: String): OfflineRegion {
        val server = selectedServer.value
        val now = Instant.now().toString()
        val refs = input.packages.map { OfflinePackageRef(it, OfflinePackages.url(server, it, input.bounds)) }
        val id = UUID.randomUUID().toString()
        val plan = RegionPlan.plan(input.bounds, input.options)
        val parts = writeStyles(id, input.bounds, plan, input.glyphs)
        val area = OfflineRegion(
            id = id, server = normalizeServer(server), name = name, bounds = input.bounds,
            layers = input.options.map { OfflineRegion.LayerRef(it.id, it.name) }, parts = parts, packages = refs,
            keepUntil = input.keepUntil, status = OfflineRegionStatus.Downloading, total = plan.total + refs.size,
            saved = 0, failed = 0, bytes = 0, estimatedBytes = input.estimatedBytes.toLong(), createdAt = now, updatedAt = now,
        )
        _areas.update { it + area }
        packageStates[id] = refs.associate { it.kind to OfflineProgress.Package.Pending }.toMutableMap()
        if (persists) repository.save(area)
        for (part in parts) packs.create(id, part, input.bounds, platform.pixelRatio)
        start(id, replace = false)
        return area
    }

    /**
     * Packs can't change shape, so the new contents get new packs; the old ones go once the new tiles pack is
     * complete, so tiles both share are never fetched twice.
     */
    suspend fun edit(id: String, input: OfflineAreaInput) {
        val area = region(id) ?: return
        packs.suspend(id)
        val server = selectedServer.value
        val boundsChanged = area.bounds != input.bounds
        val oldKinds = area.packageKinds
        val refs = input.packages.map { OfflinePackageRef(it, OfflinePackages.url(server, it, input.bounds)) }
        val refetch = input.packages.filter { boundsChanged || it !in oldKinds }.toSet()
        for (kind in oldKinds - input.packages.toSet()) files.pkg(id, kind).delete()
        cancelRequests(id)
        val plan = RegionPlan.plan(input.bounds, input.options)
        planned -= id
        val parts = writeStyles(id, input.bounds, plan, input.glyphs)
        patch(id) {
            it.copy(
                bounds = input.bounds,
                layers = input.options.map { option -> OfflineRegion.LayerRef(option.id, option.name) },
                parts = parts,
                packages = refs,
                total = plan.total + refs.size,
                keepUntil = input.keepUntil,
                estimatedBytes = input.estimatedBytes.toLong(),
                status = OfflineRegionStatus.Downloading,
                timetableUntil = it.timetableUntil.takeIf { OfflinePackageKind.Timetable in input.packages },
                timetableSavedAt = it.timetableSavedAt.takeIf { OfflinePackageKind.Timetable in input.packages },
            )
        }
        packageStates[id] = input.packages.associateWith { kind ->
            val file = files.pkg(id, kind)
            if (kind in refetch || !file.exists()) OfflineProgress.Package.Pending else OfflineProgress.Package.Saved(file.length())
        }.toMutableMap()
        for (part in parts) packs.create(id, part, input.bounds, platform.pixelRatio)
        start(id, replace = true)
    }

    fun pause(id: String) {
        packs.suspend(id)
        cancelRequests(id)
        platform.stopBackground(id)
        patch(id) { it.copy(status = OfflineRegionStatus.Paused) }
    }

    fun resume(id: String) {
        packageStates[id]?.replaceAll { _, state -> if (state == OfflineProgress.Package.Failed) OfflineProgress.Package.Pending else state }
        patch(id) { it.copy(status = OfflineRegionStatus.Downloading) }
        start(id, replace = false)
    }

    /** Revalidates every saved resource (cheap 304s for what hasn't changed) and refetches the packages. */
    suspend fun update(id: String) {
        val area = region(id) ?: return
        packs.invalidate(id)
        packageStates[id] = area.packages.orEmpty().associate { it.kind to OfflineProgress.Package.Pending }.toMutableMap()
        patch(id) { it.copy(status = OfflineRegionStatus.Downloading) }
        start(id, replace = true)
    }

    fun rename(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == region(id)?.name) return
        patch(id) { it.copy(name = trimmed) }
    }

    fun setKeepUntil(id: String, day: String?) = patch(id) { it.copy(keepUntil = day) }

    suspend fun remove(id: String) {
        platform.stopBackground(id)
        cancelRequests(id)
        packs.remove(id)
        withContext(Dispatchers.IO) { files.removeArea(id) }
        if (persists) repository.remove(id)
        _areas.update { list -> list.filter { it.id != id } }
        packageStates -= id
        planned -= id
        _percents.update { it - id }
        if (_areas.value.isEmpty()) glyphs.removeAll()
        refreshFreeSpace()
    }

    suspend fun removeExpired() {
        for (area in _areas.value.filter { KeepUntil.isExpired(it.keepUntil) }) remove(area.id)
    }

    /** Timetables are fetched again well before they run out, so offline departures stay current. */
    fun refreshTimetables(now: Long = System.currentTimeMillis()) {
        if (connectivity.isOffline) return
        val server = normalizeServer(selectedServer.value)
        for (area in _areas.value) {
            if (area.status != OfflineRegionStatus.Ready || area.server != server || area.id in refreshingTimetable) continue
            if (area.packages.orEmpty().none { it.kind == OfflinePackageKind.Timetable }) continue
            val savedAt = runCatching { Instant.parse(area.timetableSavedAt ?: area.updatedAt).toEpochMilli() }.getOrDefault(0L)
            if (now - savedAt < OfflinePackages.TIMETABLE_REFRESH_MS) continue
            refreshingTimetable += area.id
            request(area, OfflinePackageKind.Timetable)
        }
    }

    // Downloading

    /** A tap that starts work, or an interrupted download: the background worker, which then runs the area. */
    private fun start(id: String, replace: Boolean) {
        val area = region(id) ?: return
        if (area.status != OfflineRegionStatus.Downloading || connectivity.isOffline) return
        if (fixture) return
        platform.startBackground(id, replace)
        run(id)
    }

    /** From the worker: the packs and packages, so a relaunch by WorkManager carries on. */
    fun runInBackground(id: String) = run(id)

    /** From a stopped worker: the packs wait, the area stays `downloading`. */
    fun suspendInBackground(id: String) {
        if (region(id)?.status == OfflineRegionStatus.Downloading) packs.suspend(id)
    }

    private fun run(id: String) {
        val area = region(id) ?: return
        if (area.status != OfflineRegionStatus.Downloading || connectivity.isOffline) return
        packs.resume(id)
        if (area.server == normalizeServer(selectedServer.value)) {
            for (ref in area.packages.orEmpty()) {
                val state = packageStates[id]?.get(ref.kind) ?: OfflineProgress.Package.Pending
                if (state == OfflineProgress.Package.Pending && requests[key(id, ref.kind)]?.isActive != true) request(area, ref.kind)
            }
        }
        refresh(id)
    }

    private fun request(area: OfflineRegion, kind: OfflinePackageKind) {
        val server = selectedServer.value
        val target = files.pkg(area.id, kind)
        requests[key(area.id, kind)] = scope.launch {
            val result = try {
                val status = api.download(OfflinePackages.path(kind, area.bounds), server, OfflinePackages.TIMEOUT_MS) { input ->
                    files.write(target) { file -> file.outputStream().use { input.copyTo(it) } }
                }
                when {
                    status.code in 200..299 -> PackageResult.Saved(target.length())
                    status.code == 429 -> PackageResult.Retry(status.retryAfterSeconds ?: 60)
                    else -> PackageResult.Failed
                }
            } catch (_: NetworkException) {
                PackageResult.Failed
            }
            requests -= key(area.id, kind)
            packageFinished(area.id, kind, result)
        }
    }

    private sealed interface PackageResult {
        data class Saved(val bytes: Long) : PackageResult
        data object Failed : PackageResult
        data class Retry(val afterSeconds: Long) : PackageResult
    }

    private fun packageFinished(id: String, kind: OfflinePackageKind, result: PackageResult) {
        if (region(id) == null) return run { files.pkg(id, kind).delete() }
        val refreshing = kind == OfflinePackageKind.Timetable && refreshingTimetable.remove(id)
        when (result) {
            is PackageResult.Saved -> {
                packageStates.getOrPut(id) { mutableMapOf() }[kind] = OfflineProgress.Package.Saved(result.bytes)
                if (kind == OfflinePackageKind.Timetable) {
                    val (savedAt, until) = OfflinePackages.timetableDates(Instant.now())
                    patch(id) { it.copy(timetableSavedAt = savedAt, timetableUntil = until) }
                }
            }
            PackageResult.Failed -> if (!refreshing) packageStates.getOrPut(id) { mutableMapOf() }[kind] = OfflineProgress.Package.Failed
            is PackageResult.Retry -> scope.launch {
                delay(result.afterSeconds * 1_000)
                if (refreshing) refreshTimetables() else run(id)
            }
        }
        refresh(id)
    }

    private fun cancelRequests(id: String) {
        requests.keys.filter { it.startsWith("$id|") }.forEach { requests.remove(it)?.cancel() }
    }

    /** Folds the packs' and packages' progress into the record. */
    private fun refresh(id: String) {
        val area = region(id) ?: return
        if (fixture) return
        val parts = area.parts.toSet()
        val packProgress = (packs.progress(id) ?: return).filter { it.part in parts }.toMutableList()
        for (part in area.parts) {
            if (packProgress.none { it.part == part }) packProgress += OfflineProgress.Pack(part, 0, 0, precise = false, bytes = 0, complete = false)
        }
        val states = area.packages.orEmpty().map { packageStates[id]?.get(it.kind) ?: OfflineProgress.Package.Pending }
        val summary = OfflineProgress.summarize(packProgress, plannedCounts(area), states)
        val status = OfflineProgress.status(summary, paused = area.status == OfflineRegionStatus.Paused)
        if (_percents.value[id] != summary.percent) _percents.update { it + (id to summary.percent) }
        val becameReady = status == OfflineRegionStatus.Ready && area.status != OfflineRegionStatus.Ready
        if (becameReady) {
            platform.stopBackground(id)
            _readyCount.update { it + 1 }
            refreshFreeSpace()
        }
        if (status == OfflineRegionStatus.Failed && area.status != OfflineRegionStatus.Failed) {
            packs.suspend(id)
            platform.stopBackground(id)
        }
        scope.launch { packs.removeSuperseded(id, parts) }
        patch(id) {
            it.copy(
                saved = summary.saved,
                failed = summary.failed,
                bytes = summary.bytes,
                updatedAt = if (becameReady) Instant.now().toString() else it.updatedAt,
                status = status,
            )
        }
    }

    private fun patch(id: String, change: (OfflineRegion) -> OfflineRegion) {
        val current = region(id) ?: return
        val next = change(current)
        if (next == current) return
        _areas.update { list -> list.map { if (it.id == id) next else it } }
        if (persists) scope.launch { repository.save(next) }
    }

    /** Writes a region style per part the plan's sources fall in, and remembers each part's planned count. */
    private suspend fun writeStyles(id: String, bounds: OfflineBounds, plan: RegionPlan.Plan, glyphTemplate: String?): List<OfflinePart> {
        val split = RegionStyle.split(plan.sources, sources.bundledOrigins)
        glyphs.ensure(glyphTemplate, sources.fontstacks(), platform::isBundled)
        withContext(Dispatchers.IO) {
            for ((part, partSources) in split) files.writeText(files.style(id, part), RegionStyle.json(id, part, partSources).toString())
            for (part in OfflinePart.entries) if (part !in split) files.style(id, part).delete()
        }
        planned[id] = split.mapValues { (_, list) -> list.sumOf { TileMath.countTiles(it, bounds) } }
        return OfflinePart.entries.filter { it in split }
    }

    /** The plan's count per part, read back from the region styles after a relaunch. */
    private fun plannedCounts(area: OfflineRegion): Map<OfflinePart, Int> {
        planned[area.id]?.let { return it }
        val counts = area.parts.associateWith { part ->
            val style = runCatching { Json.parseToJsonElement(files.style(area.id, part).readText()).jsonObject }.getOrNull()
            (style?.get("sources") as? JsonObject).orEmpty().values.sumOf { json ->
                LayerOptions.offlineSource(LayerOptions.StyleSource.parse(json))?.let { TileMath.countTiles(it, area.bounds) } ?: 0
            }
        }
        planned[area.id] = counts
        return counts
    }

    private fun key(id: String, kind: OfflinePackageKind) = "$id|${kind.id}"

    /** The selected server's ready areas that hold packages, for search and directions with no connection (21c, 21d). */
    private fun engineRegions(regions: List<OfflineRegion>): List<OfflineEngine.Region> =
        regions.filter { it.status == OfflineRegionStatus.Ready && it.packages.orEmpty().isNotEmpty() }.map { area ->
            fun file(kind: OfflinePackageKind) = files.pkg(area.id, kind).takeIf { kind in area.packageKinds && it.exists() }
            OfflineEngine.Region(
                area.id, "${area.updatedAt}|${area.timetableSavedAt.orEmpty()}",
                file(OfflinePackageKind.Places), file(OfflinePackageKind.Timetable), file(OfflinePackageKind.Streets),
            )
        }
}
