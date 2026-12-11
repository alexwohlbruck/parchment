package app.parchment.services.place

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import app.parchment.MainActivity
import app.parchment.ParchmentApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

/**
 * The signer's login page in a Custom Tab, answered through the App Link on the web's callback page. Coming back to
 * the app without that callback counts as a cancel.
 */
class MangroveSignInFlow(private val scope: CoroutineScope) {
    private var pending: CompletableDeferred<String?>? = null
    private var left = false

    /** Runs [open], which shows the signer; the callback URL, or null when the person came back without one. */
    suspend fun authenticate(open: () -> Unit): String? {
        pending?.complete(null)
        val result = CompletableDeferred<String?>().also { pending = it }
        left = false
        open()
        return try {
            result.await()
        } finally {
            if (pending === result) pending = null
        }
    }

    fun deliver(url: String) {
        pending?.complete(url)
    }

    fun onAppStopped() {
        if (pending != null) left = true
    }

    fun onAppResumed() {
        val waiting = pending ?: return
        if (!left) return
        scope.launch {
            delay(CALLBACK_GRACE_MS)
            waiting.complete(null)
        }
    }

    private companion object {
        /** The callback reaches the app just before it resumes; this covers the hop. */
        const val CALLBACK_GRACE_MS = 500L
    }
}

/** Receives the signer's redirect to the web's callback page, hands it on and closes the Custom Tab above the app. */
class MangroveCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.dataString?.let { (application as ParchmentApp).container.mangroveSignIn.deliver(it) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
