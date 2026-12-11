package app.parchment.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import app.parchment.lib.watch.WatchCommand
import app.parchment.wear.services.auth.DeviceCodePoller
import app.parchment.wear.theme.WearTheme
import app.parchment.wear.views.account.AccountScreen
import app.parchment.wear.views.guidance.GuidanceScreen
import app.parchment.wear.views.guidance.GuidanceViewModel
import app.parchment.wear.views.home.HomeScreen
import app.parchment.wear.views.home.HomeViewModel
import app.parchment.wear.views.home.SavedPlacesScreen
import app.parchment.wear.views.home.modeFor
import app.parchment.wear.views.route.RouteOverviewScreen
import app.parchment.wear.views.route.RouteViewModel
import app.parchment.wear.views.route.StepsScreen
import app.parchment.wear.views.signin.SignInScreen
import app.parchment.wear.views.signin.SignInState
import app.parchment.wear.views.signin.SignInViewModel
import app.parchment.wear.views.signin.SigningInScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val fixture = if (BuildConfig.FIXTURES) intent.getStringExtra(EXTRA_FIXTURE)?.let { WatchFixtures.apply(it, container) } else null
        setContent { WearTheme { WatchApp(container, fixture) } }
    }

    override fun onStart() {
        super.onStart()
        container.scope.launch { container.phone.send(WatchCommand.WatchActive(true)) }
    }

    override fun onStop() {
        super.onStop()
        container.scope.launch { container.phone.send(WatchCommand.WatchActive(false)) }
    }

    companion object {
        const val EXTRA_FIXTURE = "watch-fixture"
    }
}

private const val SIGNING_IN_MS = 1_500L

@Composable
private fun WatchApp(container: WearContainer, fixture: Fixture?) {
    val scope = rememberCoroutineScope()
    val deps = remember { fixture?.deps ?: LiveDeps(container) }
    val session by container.sessions.session.collectAsStateWithLifecycle()
    val context by container.store.context.collectAsStateWithLifecycle()
    val received by container.store.guidance.collectAsStateWithLifecycle()
    val phone by container.phone.phone.collectAsStateWithLifecycle()
    var signingInAs by remember { mutableStateOf(fixture?.signingInAs) }
    var turnPage by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        container.sessions.session.drop(1).collect { next ->
            if (next != null) {
                signingInAs = next.handle ?: ""
                delay(SIGNING_IN_MS)
                signingInAs = null
            }
        }
    }
    val tint = if (turnPage) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background
    AppScaffold(containerColor = tint) {
        when {
            signingInAs != null -> SigningInScreen(signingInAs?.ifEmpty { null })
            session == null -> {
                val signIn = remember {
                    SignInViewModel(
                        scope,
                        requestFromPhone = { container.auth.requestFromPhone() },
                        openOnPhone = container.phone::openOnPhone,
                        requestCode = { container.auth.deviceCodes.request(container.auth.deviceId, container.auth.model) },
                        awaitCode = { DeviceCodePoller(container.auth.deviceCodes::poll).await(it) },
                        adopt = container.auth::adoptGrant,
                        initial = fixture?.signIn ?: SignInState.Idle,
                    )
                }
                SignInScreen(signIn)
            }
            else -> SignedIn(container, deps, fixture?.start ?: "home", phoneInReach = deps.phoneInReach ?: (phone != null), onTurnPage = { turnPage = it })
        }
    }
}

@Composable
private fun SignedIn(container: WearContainer, deps: WatchDeps, start: String, phoneInReach: Boolean, onTurnPage: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val nav = rememberSwipeDismissableNavController()
    val context by container.store.context.collectAsStateWithLifecycle()
    val received by container.store.guidance.collectAsStateWithLifecycle()
    val home = remember { HomeViewModel(scope, deps::here, deps::estimate) }
    val guidance = remember { GuidanceViewModel(scope) { container.phone.send(it) } }
    fun routeTo(id: String): RouteViewModel? = container.store.place(id)?.let { place ->
        RouteViewModel(scope, place, modeFor(container.store.context.value, place), deps::here, deps::plan, deps::start)
    }
    val startRoute = start.substringBefore('/')
    var route by remember { mutableStateOf(if (startRoute == ROUTE || startRoute == STEPS) routeTo(start.substringAfter('/')) else null) }
    fun openRoute(id: String) {
        route = routeTo(id)
    }
    // The phone started guidance: show it, from wherever the user is.
    LaunchedEffect(received?.state?.active) {
        if (received?.state?.active == true && nav.currentDestination?.route != GUIDANCE) nav.navigate(GUIDANCE)
    }
    SwipeDismissableNavHost(nav, startDestination = startRoute) {
        composable(HOME) {
            HomeScreen(
                context = context,
                guidance = received?.state,
                model = home,
                locationGranted = { deps.locationGranted },
                openGuidance = { nav.navigate(GUIDANCE) },
                openPlace = { openRoute(it.id); nav.navigate(ROUTE) },
                openSaved = { nav.navigate(SAVED) },
                openAccount = { nav.navigate(ACCOUNT) },
            )
        }
        composable(SAVED) { SavedPlacesScreen(context, home) { openRoute(it.id); nav.navigate(ROUTE) } }
        composable(ROUTE) {
            route?.let { model ->
                RouteOverviewScreen(model, phoneInReach, openSteps = { nav.navigate(STEPS) }, started = { nav.navigate(GUIDANCE) })
            }
        }
        composable(STEPS) { route?.let { StepsScreen(it, context?.settings?.metric ?: true) } }
        composable(GUIDANCE) {
            GuidanceScreen(received, guidance, onTurnPage) {
                onTurnPage(false)
                nav.popBackStack(HOME, inclusive = false)
            }
        }
        composable(ACCOUNT) {
            AccountScreen(context?.account?.handle) { scope.launch { container.auth.signOut() } }
        }
    }
}

private const val HOME = "home"
private const val SAVED = "saved"
private const val ROUTE = "route"
private const val STEPS = "steps"
private const val GUIDANCE = "guidance"
private const val ACCOUNT = "account"
