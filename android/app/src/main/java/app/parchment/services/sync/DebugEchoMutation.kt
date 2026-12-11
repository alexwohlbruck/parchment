package app.parchment.services.sync

import android.util.Log
import app.parchment.lib.api.ApiClient
import kotlinx.serialization.json.JsonElement

/** `--debug-mutations`: `debug:echo` posts its payload to the realtime fixture's `/__fixture/echo`. */
class DebugEchoMutation(private val api: ApiClient, private val server: () -> String?) : MutationHandler {
    override suspend fun execute(payload: JsonElement, ctx: MutationContext) {
        val server = server() ?: error("No account is open")
        api.send("POST", "__fixture/echo", payload.toString(), server)
        Log.d(TAG, "replayed $payload")
    }

    override fun rollback(payload: JsonElement) {
        Log.d(TAG, "rolled back $payload")
    }

    companion object {
        const val TYPE = "debug:echo"
        private const val TAG = "DebugEcho"
    }
}
