package app.parchment

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import android.view.View
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import app.parchment.services.identity.FixtureSeed
import app.parchment.lib.guidance.SimulationScript
import app.parchment.lib.guidance.pipOnLeave
import app.parchment.lib.guidance.pipPhase
import app.parchment.lib.router.RoutePath
import app.parchment.lib.router.publicLinkTarget
import app.parchment.router.LaunchOptions
import app.parchment.lib.ask.OpenRouterPkce
import app.parchment.router.Route
import app.parchment.services.platform.PlatformIntents
import app.parchment.services.library.MapFileOpener
import app.parchment.services.system.shortcutGroups
import app.parchment.components.command.paletteAvailable
import app.parchment.lib.guidance.PipPhase
import app.parchment.services.guidance.GuidanceNotification
import app.parchment.services.guidance.GuidancePip
import app.parchment.services.platform.isLaptop
import app.parchment.stores.HistoryStore
import app.parchment.stores.developer.DeveloperSettings
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.parchment.components.shell.LaunchSplash
import app.parchment.components.shell.LaunchTiming

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_PATH = "open-path"
    }

    @SuppressLint("ThreadConstraint") // The debug widget fixture only sets sample data in memory.
    override fun onCreate(savedInstanceState: Bundle?) {
        LaunchTiming.mark("activity")
        LaunchSplash.install(this, fresh = savedInstanceState == null)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ParchmentApp).container
        if (savedInstanceState == null) container.openMapAhead()
        val launch = LaunchOptions.from(intent)
        container.allowSecureScreenshots = launch.allowScreenshots
        with(launch.dataLayer) {
            container.applyDebugLaunch(realtimeLog, throwingHandler, debugMutations)
            if (debugMutations) enqueueLabel?.let(container::enqueueDebugEcho)
        }
        when {
            launch.simulateGuidance != null -> container.simulateGuidance(launch.simulateGuidance, launch.simulationScript?.let(SimulationScript::parse))
            BuildConfig.DEBUG -> DeveloperSettings(this).speedMps?.let(container::simulateGuidance)
        }
        launch.transitScenario?.let(container::stageTransit)
        if (launch.richGuidance) container.forceRichGuidance = true
        if (launch.timelineFixture) {
            container.timelineFixture = true
            container.timelineStore.fixture = app.parchment.views.debug.TimelineFixture::history
            container.placeVisitsStore.fixture = { app.parchment.views.debug.TimelineFixture.visits() }
        }
        if (launch.friendsFixture) app.parchment.views.debug.FriendsFixture.install(container, devices = launch.devicesFixture)
        if (launch.adminFixture) app.parchment.views.debug.AdminFixture.install(container)
        if (launch.osmFixture) container.osmAccount.fixture = app.parchment.views.debug.OsmFixture
        if (launch.widgetFixture) app.parchment.views.debug.WidgetFixture.install(container)
        launch.watchFixture?.let { app.parchment.views.debug.WatchFixture.install(container, it) }
        launch.frequentsFixture?.let { container.bookmarksStore.fixture = app.parchment.views.debug.FrequentsFixture.bookmarks(it) }
        launch.notificationFixture?.let { app.parchment.views.debug.NotificationFixture.post(this, container, it) }
        container.tileStatusFixture = launch.tileStatusFixture
        launch.askFixture?.let { container.useAskFixture(app.parchment.views.debug.AskFixture(this, it)) }
        if (launch.fillDock) container.fillWatchedDock()
        container.offlineStore.fixture = launch.offlineFixtureAreas
        if (launch.offlineClearAmbient) container.offlinePacks.clearAmbientCache()
        container.afterQuickStart(container.offlineStore::start)
        launch.server?.let(container.serverStore::select)
        launch.mapillaryGraph?.let { container.mapillaryGraph.graphUrl = it }
        launch.accent?.let(container.themeStore::setAccent)
        launch.fixtureSeed?.let { seed ->
            FixtureSeed.save(this, seed)
            container.identityStore.fixtureSeed = seed
        }
        launch.sessionToken?.let { container.authStore.useSession(it, launch.server) }
        container.onboardingStore.preview = launch.onboarding
        openFrom(intent)
        watchPictureInPicture(container)
        holdFirstFrameUntil { container.isKnown.value }
        LaunchTiming.mark("activity created")
        setContent {
            ProvideAppContainer(container) {
                App(launch)
            }
        }
    }

    @SuppressLint("RestrictedApi") // Lint mistakes the public Activity method for the library-only one it overrides.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val typing = getSystemService(InputMethodManager::class.java)?.isAcceptingText == true
        val container = (application as ParchmentApp).container
        if (container.keyShortcuts.dispatch(event, typing)) return true
        if (!container.keyShortcuts.held && undoShortcut(event, container.historyStore, typing)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        val strings = (application as ParchmentApp).container.strings
        data += shortcutGroups(paletteAvailable(this)) { strings.t(it) }
        data += KeyboardShortcutGroup(
            getString(R.string.app_name),
            listOf(
                KeyboardShortcutInfo(strings.t("general.undo"), KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo(strings.t("general.redo"), KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON),
                KeyboardShortcutInfo(strings.t("general.redo"), KeyEvent.KEYCODE_Y, KeyEvent.META_CTRL_ON),
            ),
        )
    }

    override fun onResume() {
        super.onResume()
        (application as ParchmentApp).container.mangroveSignIn.onAppResumed()
    }

    override fun onStop() {
        super.onStop()
        (application as ParchmentApp).container.mangroveSignIn.onAppStopped()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    private fun openFrom(intent: Intent?) {
        intent ?: return
        val container = (application as ParchmentApp).container
        if (PlatformIntents.handle(this, intent, container)) return
        if (MapFileOpener.accepts(intent)) return MapFileOpener.open(this, intent, container)
        openGuidanceFrom(intent)
        openLinkFrom(intent)
        openPathFrom(intent)
    }

    /** Guidance shrinks into picture-in-picture on leaving the app (not on a laptop); arriving opens it full screen, ending closes it. */
    private fun watchPictureInPicture(container: AppContainer) {
        val store = container.guidanceStore
        val laptop = isLaptop()
        lifecycleScope.launch {
            combine(store.state.map(::pipPhase), container.navigationPreferencesStore.guidance, container.pipPreview) { phase, _, preview ->
                (if (preview != null) PipPhase.Guiding else phase) to store.isMuted
            }
                .distinctUntilChanged()
                .collect { (phase, muted) ->
                    setPictureInPictureParams(GuidancePip.params(this@MainActivity, pipOnLeave(phase, laptop), muted, container.strings))
                    if (!isInPictureInPictureMode) return@collect
                    when (phase) {
                        PipPhase.Arrived -> startActivity(Intent(this@MainActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                        PipPhase.Off -> moveTaskToBack(false)
                        PipPhase.Guiding -> Unit
                    }
                }
        }
    }

    /** A notification of ours that opens a page, such as recording's Settings section. */
    private fun openPathFrom(intent: Intent?) {
        val path = intent?.getStringExtra(EXTRA_OPEN_PATH) ?: return
        RoutePath.parse(path, includeDeveloper = false)?.let { (application as ParchmentApp).container.incomingRoute.value = it }
    }

    /** An App Link, OpenRouter's or OpenStreetMap's sign-in coming back, a `geo:` URI or another maps app's link. */
    private fun openLinkFrom(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val container = (application as ParchmentApp).container
        val url = intent.dataString ?: return
        if (Uri.parse(url).path == app.parchment.lib.onboarding.OsmCallback.PATH) {
            container.osmConnect.callbacks.value = app.parchment.lib.onboarding.OsmCallback.parse(url)
            return
        }
        if (Uri.parse(url).path == OpenRouterPkce.CALLBACK_PATH) {
            val uri = Uri.parse(url)
            container.incomingRoute.value = Route.ConnectOpenRouter(uri.getQueryParameter("code"), uri.getQueryParameter("state"))
            return
        }
        publicLinkTarget(url, container.serverStore.selected.value)?.let {
            container.openLink(it)
            return
        }
        PlatformIntents.openLink(url, container)
    }

    private fun openGuidanceFrom(intent: Intent?) {
        if (intent?.getBooleanExtra(GuidanceNotification.EXTRA_OPEN_GUIDANCE, false) != true) return
        (application as ParchmentApp).container.guidanceOpenRequests.update { it + 1 }
    }

    // Keeps the splash up until preferences and the last session load, so nobody sees a light frame or the sign-in screen first.
    private fun holdFirstFrameUntil(ready: () -> Boolean) {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!ready()) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                LaunchTiming.mark("first app frame")
                return true
            }
        })
    }
}

/** Ctrl+Z undoes, Ctrl+Shift+Z and Ctrl+Y redo: the newest scope's, else the library's. A focused field keeps its own unless the scope asks. */
private fun undoShortcut(event: KeyEvent, history: HistoryStore, typing: Boolean): Boolean {
    if (event.action != KeyEvent.ACTION_DOWN || !(event.isCtrlPressed || event.isMetaPressed)) return false
    return when {
        event.keyCode == KeyEvent.KEYCODE_Z && !event.isShiftPressed -> history.undoKey(typing)
        event.keyCode == KeyEvent.KEYCODE_Z || event.keyCode == KeyEvent.KEYCODE_Y -> history.redoKey(typing)
        else -> false
    }
}
