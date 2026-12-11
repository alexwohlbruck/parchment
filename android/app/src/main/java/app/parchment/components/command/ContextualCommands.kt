package app.parchment.components.command

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import app.parchment.LocalAppContainer
import app.parchment.lib.command.Command

/**
 * The web's `useContextualCommands`: offers [commands] in the palette, under [context], for as long as the caller is
 * composed. A null [context] offers nothing.
 */
@Composable
fun ContextualCommands(context: String?, commands: List<Command>) {
    val store = LocalAppContainer.current.commandStore
    val owner = remember { Any() }
    DisposableEffect(store, context, commands) {
        store.setContextual(owner, if (context == null) emptyList() else commands.map { it.copy(context = context) })
        onDispose { store.clearContextual(owner) }
    }
}
