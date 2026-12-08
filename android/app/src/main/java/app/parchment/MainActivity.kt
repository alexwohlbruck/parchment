package app.parchment

import android.content.Intent
import android.os.Bundle
import app.parchment.services.guidance.GuidanceNotification
import kotlinx.coroutines.flow.update
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import app.parchment.lib.guidance.SimulationScript
import app.parchment.router.LaunchOptions
import app.parchment.lib.router.publicLinkTarget

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ParchmentApp).container
        val launch = LaunchOptions.from(intent)
        container.allowSecureScreenshots = launch.allowScreenshots
        with(launch.dataLayer) {
            container.applyDebugLaunch(realtimeLog, throwingHandler, debugMutations)
            if (debugMutations) enqueueLabel?.let(container::enqueueDebugEcho)
        }
        launch.simulateGuidance?.let { container.simulateGuidance(it, launch.simulationScript?.let(SimulationScript::parse)) }
        launch.transitScenario?.let(container::stageTransit)
        if (launch.richGuidance) container.forceRichGuidance = true
        if (launch.timelineFixture) {
            container.timelineFixture = true
            container.timelineStore.fixture = app.parchment.views.debug.TimelineFixture::history
            container.placeVisitsStore.fixture = { app.parchment.views.debug.TimelineFixture.visits() }
        }
        if (launch.fillDock) container.fillWatchedDock()
        launch.server?.let(container.serverStore::select)
        launch.accent?.let(container.themeStore::setAccent)
        launch.sessionToken?.let { container.authStore.useSession(it, launch.server) }
        openGuidanceFrom(intent)
        openLinkFrom(intent)
        holdFirstFrameUntil { container.storage.isLoaded }
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                App(launch)
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val typing = getSystemService(InputMethodManager::class.java)?.isAcceptingText == true
        if (!typing && (application as ParchmentApp).container.keyShortcuts.dispatch(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openGuidanceFrom(intent)
        openLinkFrom(intent)
    }

    /** An App Link to a shared collection or route. */
    private fun openLinkFrom(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val container = (application as ParchmentApp).container
        val url = intent.dataString ?: return
        publicLinkTarget(url, container.serverStore.selected.value)?.let(container::openLink)
    }

    private fun openGuidanceFrom(intent: Intent?) {
        if (intent?.getBooleanExtra(GuidanceNotification.EXTRA_OPEN_GUIDANCE, false) != true) return
        (application as ParchmentApp).container.guidanceOpenRequests.update { it + 1 }
    }

    // Keeps the splash up until preferences load, so a dark-mode user never sees a light frame.
    private fun holdFirstFrameUntil(ready: () -> Boolean) {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!ready()) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }
}
