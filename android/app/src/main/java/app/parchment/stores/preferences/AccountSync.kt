package app.parchment.stores.preferences

import app.parchment.lib.preferences.overlayPaths
import app.parchment.lib.preferences.sameValue
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * A synced setting group, named by its dot path from the preferences root (`app.theme`,
 * `account.unitSystem`). [read] is the device's value for the fields the app owns; [apply] takes
 * the account's, ignoring a null (a section the account doesn't have).
 */
class SyncedSection(
    val path: String,
    val read: () -> JsonElement?,
    val apply: (JsonElement?) -> Unit,
)

/**
 * Saves each section to the account as it changes on this device, like the web's `account-sync.ts`.
 * Nothing is sent until [adopt] has taken the account's copy. Paths the device keeps to itself are
 * neither sent nor taken, and fields only other clients know are carried through untouched.
 * [schedule] runs its block after the debounce, replacing any block still waiting.
 */
class AccountSync(
    private val sections: List<SyncedSection>,
    private val devicePaths: (prefix: String) -> List<String>,
    private val save: suspend (patch: Map<String, JsonElement>) -> Unit,
    private val schedule: (suspend () -> Unit) -> Unit,
) {
    var linked = false
        private set
    private var adopting = false
    private var pending = mapOf<String, JsonElement>()
    private var account = mapOf<String, JsonElement?>()
    private val sent = mutableMapOf<String, JsonElement?>()

    /** Bumped on sign-out so a save in flight can't requeue into the next account. */
    private var session = 0

    val hasPending get() = pending.isNotEmpty()

    /** The account's copy of [path], from the last fetch or save. */
    fun accountValue(path: String): JsonElement? = account[path]

    /** A section's value changed on this device. */
    fun changed(path: String) {
        if (!linked || adopting) return
        val section = section(path) ?: return
        val value = section.read()
        if (value == sent[path]) return
        sent[path] = value
        queue(section)
    }

    /** Which settings this device keeps to itself changed, so each section's value to send may have. */
    fun devicePathsChanged() {
        if (linked) sections.forEach(::queue)
    }

    /**
     * Applies the account's values, this device's standing in for any it keeps to itself or has yet
     * to save, then seeds the account with this device's for any section it never saved.
     */
    fun adopt(remote: Map<String, JsonElement?>) {
        account = remote
        adopting = true
        try {
            for (section in sections) {
                val kept = if (section.path in pending) listOf("") else devicePaths(section.path)
                section.apply(overlayPaths(remote[section.path], section.read(), kept))
            }
        } finally {
            adopting = false
        }
        for (section in sections) sent[section.path] = section.read()
        linked = true
        sections.filter { remote[it.path] == null || it.path in pending }.forEach(::queue)
    }

    /** Sends anything a failed save left queued. */
    suspend fun retry() {
        if (linked && hasPending) flush()
    }

    fun signedOut() {
        linked = false
        pending = emptyMap()
        account = emptyMap()
        session++
    }

    private fun section(path: String) = sections.firstOrNull { it.path == path }

    /** The account's copy with the device's own fields over it, then the account's back at device-only paths. */
    private fun valueFor(section: SyncedSection): JsonElement? {
        val stored = account[section.path]
        val owned = section.read()
        val merged = if (stored is JsonObject && owned is JsonObject) JsonObject(stored + owned) else owned
        return overlayPaths(merged, stored, devicePaths(section.path))
    }

    private fun queue(section: SyncedSection) {
        val value = valueFor(section)
        if (value == null || sameValue(value, account[section.path])) {
            pending = pending - section.path
            return
        }
        pending = pending + (section.path to value)
        schedule(::flush)
    }

    private suspend fun flush() {
        val patch = pending
        val queuedIn = session
        pending = emptyMap()
        if (patch.isEmpty()) return
        try {
            save(patch)
            if (queuedIn == session) account = account + patch
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (queuedIn == session) pending = patch + pending
        }
    }
}
