package app.parchment.lib.sync

import java.util.UUID

// The web's lib/sync/offline-id.ts: a placeholder id until an offline create replays.

const val OFFLINE_ID_PREFIX = "offline-"

fun newOfflineId(): String = OFFLINE_ID_PREFIX + UUID.randomUUID()

fun isOfflineId(id: String?): Boolean = id?.startsWith(OFFLINE_ID_PREFIX) == true
