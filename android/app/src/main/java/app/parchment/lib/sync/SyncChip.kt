package app.parchment.lib.sync

import app.parchment.services.connectivity.ConnectivityStatus

/** The status chip's words (`SyncStatus.vue`): offline, reconnecting, syncing, failed, else pending. */
fun syncChipLabelKey(status: ConnectivityStatus, flushing: Boolean, hasFailed: Boolean): String = when {
    status == ConnectivityStatus.Offline -> "offline.badge"
    status == ConnectivityStatus.Reconnecting -> "offline.reconnecting"
    flushing -> "offline.sync.syncing"
    hasFailed -> "offline.sync.failed"
    else -> "offline.sync.title"
}

/** The failure toast: the one change's label, or how many have failed. */
fun syncFailureToast(failedLabels: List<String>): Pair<String, Map<String, Any?>>? = when {
    failedLabels.isEmpty() -> null
    failedLabels.size == 1 -> "offline.sync.failedToast" to mapOf("label" to failedLabels.single())
    else -> "offline.sync.failedManyToast" to mapOf("count" to failedLabels.size)
}
