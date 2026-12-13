package app.parchment.lib.watch

import kotlinx.serialization.Serializable

/** A collection as the watch lists it (31o): the user's own, then those friends share, and private ones 31m's keys open. */
@Serializable
data class WatchCollection(
    val id: String,
    val name: String,
    val places: List<WatchPlace>,
    /** The friend who shared it; null for the user's own. */
    val sharedBy: String? = null,
    val writable: Boolean = true,
)
