package app.parchment.stores.preferences

import app.parchment.lib.ask.ASK_KEEP_DAYS_OPTIONS
import app.parchment.lib.ask.askPreferences
import app.parchment.lib.ask.toJson
import app.parchment.services.preferences.PreferencesService
import app.parchment.types.AskPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * `ask-preferences.store.ts` and `ask-settings.service.ts`: the account's Ask settings, changed here at once and on the
 * account, put back if the account refuses. [enabledChanged] reloads access.
 */
class AskPreferencesStore(private val service: PreferencesService, private val enabledChanged: suspend () -> Unit) {
    private val _preferences = MutableStateFlow(AskPreferences())
    val preferences: StateFlow<AskPreferences> = _preferences.asStateFlow()

    /** The account's copy, from a fetch or a push (11b). */
    fun adopt(json: JsonElement?) {
        _preferences.value = askPreferences(json as? JsonObject)
    }

    /** False when the account refused, with the change put back. */
    suspend fun update(change: (AskPreferences) -> AskPreferences): Boolean {
        val previous = _preferences.value
        val next = change(previous).let { if (it.keepDays in ASK_KEEP_DAYS_OPTIONS) it else it.copy(keepDays = previous.keepDays) }
        if (next == previous) return true
        _preferences.value = next
        return try {
            service.saveAsk(next.toJson())?.let(::adopt)
            if (next.enabled != previous.enabled) enabledChanged()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _preferences.value = previous
            false
        }
    }
}
