package app.parchment.wear.lib.offline

import app.parchment.lib.map.GeoBounds
import app.parchment.lib.watch.WatchOfflineArea
import kotlinx.serialization.Serializable

@Serializable
enum class AreaSource { Watch, Phone }

@Serializable
enum class AreaPhase { Pending, Rendering, Downloading, Ready, Failed }

/** One saved area on the watch and its pack (31l). [packId] and the counts arrive as the server makes it. */
@Serializable
data class OfflineArea(
    val id: String,
    val name: String,
    val west: Double,
    val south: Double,
    val east: Double,
    val north: Double,
    val source: AreaSource,
    val variant: String,
    val scale: Int,
    val phase: AreaPhase = AreaPhase.Pending,
    val packId: String? = null,
    /** 0–1 of the current phase. */
    val progress: Float = 0f,
    val bytes: Long = 0,
    val estimatedBytes: Long = 0,
    val version: String? = null,
    val downloadedAtMs: Long = 0,
    val usedAtMs: Long = 0,
) {
    val bounds: GeoBounds get() = GeoBounds(west, south, east, north)
}

/** What a row says about an area, before it is worded. */
sealed interface AreaStatus {
    data object Ready : AreaStatus
    data object WaitingWifi : AreaStatus
    data object WaitingCharge : AreaStatus
    data class Downloading(val percent: Int) : AreaStatus
    data object Failed : AreaStatus
}

/**
 * Where an area stands for its row: ready, failed, or on its way. A pack still to fetch waits for what the download
 * needs first (Wi-Fi, then the charger); otherwise it shows one percentage across rendering and downloading.
 */
fun areaStatus(area: OfflineArea, unmetered: Boolean, charging: Boolean, needsCharging: Boolean = true): AreaStatus = when (area.phase) {
    AreaPhase.Ready -> AreaStatus.Ready
    AreaPhase.Failed -> AreaStatus.Failed
    else -> when {
        !unmetered -> AreaStatus.WaitingWifi
        needsCharging && !charging -> AreaStatus.WaitingCharge
        else -> AreaStatus.Downloading(overallPercent(area))
    }
}

private fun overallPercent(area: OfflineArea): Int = when (area.phase) {
    AreaPhase.Rendering -> (area.progress * RENDER_SHARE * 100).toInt()
    AreaPhase.Downloading -> ((RENDER_SHARE + area.progress * (1 - RENDER_SHARE)) * 100).toInt()
    else -> 0
}.coerceIn(0, 99)

private const val RENDER_SHARE = 0.5f

/**
 * The watch's areas after the phone sends its list: the phone's new ones added, ones it no longer has removed, and
 * the watch's own left alone. The returned removals are the packs to delete.
 */
fun syncPhoneAreas(current: List<OfflineArea>, phone: List<WatchOfflineArea>, variant: String, scale: Int, nowMs: Long): Pair<List<OfflineArea>, List<OfflineArea>> {
    val wanted = phone.associateBy { PHONE_PREFIX + it.id }
    val removed = current.filter { it.source == AreaSource.Phone && it.id !in wanted }
    val kept = current.filter { it !in removed }.map { area ->
        val from = wanted[area.id] ?: return@map area
        if (from.west == area.west && from.south == area.south && from.east == area.east && from.north == area.north) area.copy(name = from.name)
        else area.copy(name = from.name, west = from.west, south = from.south, east = from.east, north = from.north, phase = AreaPhase.Pending, packId = null, progress = 0f)
    }
    val added = wanted.filterKeys { id -> kept.none { it.id == id } }.map { (id, a) ->
        OfflineArea(id, a.name, a.west, a.south, a.east, a.north, AreaSource.Phone, variant, scale, usedAtMs = nowMs)
    }
    return (kept + added) to removed
}

private const val PHONE_PREFIX = "phone-"

/** 1 GB of packs on the watch by default (31l *Downloading*). */
const val OFFLINE_CAP_BYTES = 1_000_000_000L
