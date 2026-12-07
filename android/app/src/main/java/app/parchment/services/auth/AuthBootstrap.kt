package app.parchment.services.auth

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import app.parchment.services.realtime.RealtimeService
import app.parchment.services.sync.MutationQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** One feature's load after an account opens; [permission], when set, gates it. */
class BootstrapStep(val name: String, val permission: String? = null, val run: suspend () -> Unit)

/**
 * The web's `bootstrapAuthenticatedUser`, plus the app lifecycle the web doesn't have: the socket
 * suspends in the background, and coming back to the foreground fires the `foreground` signal.
 */
class AuthBootstrap(
    private val steps: List<BootstrapStep>,
    private val realtime: RealtimeService,
    private val queue: MutationQueue,
    private val scope: CoroutineScope,
) : DefaultLifecycleObserver {
    private val foregroundListeners = CopyOnWriteArrayList<() -> Unit>()
    private val backgroundListeners = CopyOnWriteArrayList<() -> Unit>()
    private var stopped = false

    /** Starts each step in the web's order, none able to stop the next, then connects the socket. */
    fun run(permissions: Set<String>) {
        for (step in steps) {
            if (step.permission != null && step.permission !in permissions) continue
            scope.launch {
                try {
                    step.run()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "${step.name} failed to load", e)
                }
            }
        }
        realtime.connect()
    }

    /** Runs [listener] each time the app returns to the foreground; not on the first launch. */
    fun onForeground(listener: () -> Unit): () -> Unit {
        foregroundListeners += listener
        return { foregroundListeners -= listener }
    }

    /** Runs [listener] each time the app leaves the foreground. */
    fun onBackground(listener: () -> Unit): () -> Unit {
        backgroundListeners += listener
        return { backgroundListeners -= listener }
    }

    /** Follows the process lifecycle for the app's lifetime. */
    fun observe(lifecycle: Lifecycle) = lifecycle.addObserver(this)

    override fun onStart(owner: LifecycleOwner) {
        realtime.enterForeground()
        if (!stopped) return
        stopped = false
        scope.launch { queue.flush() }
        foregroundListeners.forEach { it() }
    }

    override fun onStop(owner: LifecycleOwner) {
        stopped = true
        realtime.enterBackground()
        backgroundListeners.forEach { it() }
    }

    private companion object {
        const val TAG = "AuthBootstrap"
    }
}
