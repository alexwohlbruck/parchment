package app.parchment.wear.lib.offline

import app.parchment.lib.map.GeoBounds
import app.parchment.lib.watch.WatchOfflineArea
import kotlinx.serialization.Serializable

@Serializable
enum class AreaSource { Watch, Phone }

@Serializable
enum class AreaPhase { Pending, Downloading, Ready, Failed }

/** One saved area on the watch (31l), kept as the engine's offline region of the same id. */
@Serializable
data class OfflineArea(
    val id: String,
    val name: String,
    val west: Double,
    val south: Double,
    val east: Double,
    val north: Double,
    val source: AreaSource,
    val phase: AreaPhase = AreaPhase.Pending,
    /** 0–1 of the download. */
    val progress: Float = 0f,
    val bytes: Long = 0,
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
 * Where an area stands for its row: ready, failed, or on its way. An area still to fetch waits for what the download
 * needs first (Wi-Fi, then the charger); otherwise it shows its percentage.
 */
fun areaStatus(area: OfflineArea, unmetered: Boolean, charging: Boolean, needsCharging: Boolean = true): AreaStatus = when (area.phase) {
    AreaPhase.Ready -> AreaStatus.Ready
    AreaPhase.Failed -> AreaStatus.Failed
    else -> when {
        !unmetered -> AreaStatus.WaitingWifi
        needsCharging && !charging -> AreaStatus.WaitingCharge
        else -> AreaStatus.Downloading(if (area.phase == AreaPhase.Downloading) (area.progress * 100).toInt().coerceIn(0, 99) else 0)
    }
}

/**
 * The watch's areas after the phone sends its list: the phone's new ones added, ones it no longer has removed, and
 * the watch's own left alone. The returned removals are the regions to delete.
 */
fun syncPhoneAreas(current: List<OfflineArea>, phone: List<WatchOfflineArea>, nowMs: Long): Pair<List<OfflineArea>, List<OfflineArea>> {
    val wanted = phone.associateBy { PHONE_PREFIX + it.id }
    val removed = current.filter { it.source == AreaSource.Phone && it.id !in wanted }
    val kept = current.filter { it !in removed }.map { area ->
        val from = wanted[area.id] ?: return@map area
        if (from.west == area.west && from.south == area.south && from.east == area.east && from.north == area.north) area.copy(name = from.name)
        else area.copy(name = from.name, west = from.west, south = from.south, east = from.east, north = from.north, phase = AreaPhase.Pending, progress = 0f)
    }
    val added = wanted.filterKeys { id -> kept.none { it.id == id } }.map { (id, a) ->
        OfflineArea(id, a.name, a.west, a.south, a.east, a.north, AreaSource.Phone, usedAtMs = nowMs)
    }
    return (kept + added) to removed
}

private const val PHONE_PREFIX = "phone-"

/** 1 GB of saved areas on the watch by default (31l *Downloading*). */
const val OFFLINE_CAP_BYTES = 1_000_000_000L
