package app.parchment.stores.command

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.command.Command
import app.parchment.lib.command.CommandUse
import app.parchment.lib.command.recordCommandUse
import app.parchment.stores.PreferenceStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The command palette's state (`command.store`, `command-usage.store`): whether it's open, the contextual commands the
 * open views offer, and the device's recent uses that rank Frequent.
 */
class CommandStore(storage: PreferenceStorage) {
    private val owners = MutableStateFlow<Map<Any, List<Command>>>(emptyMap())
    private val storedUses = storage.json(USES, emptyList<CommandUse>())

    /** Contextual commands, oldest owner first. */
    val contextual: StateFlow<Map<Any, List<Command>>> = owners.asStateFlow()

    val uses: StateFlow<List<CommandUse>> = storedUses.flow

    private val open = MutableStateFlow(false)
    val paletteOpen: StateFlow<Boolean> = open.asStateFlow()

    fun setContextual(owner: Any, commands: List<Command>) = owners.update { it + (owner to commands) }

    fun clearContextual(owner: Any) = owners.update { it - owner }

    /** The contextual command with [id] an open view offers, newest first, as Ctrl+D runs a place's Directions. */
    fun contextualCommand(id: String): Command? = owners.value.values.reversed().firstNotNullOfOrNull { list -> list.firstOrNull { it.id == id } }

    fun record(id: String, now: Long = System.currentTimeMillis()) {
        storedUses.value = recordCommandUse(storedUses.value, id, now)
    }

    fun openPalette() {
        open.value = true
    }

    fun togglePalette() = open.update { !it }

    fun closePalette() {
        open.value = false
    }

    private companion object {
        val USES = stringPreferencesKey("parchment-command-uses")
    }
}
