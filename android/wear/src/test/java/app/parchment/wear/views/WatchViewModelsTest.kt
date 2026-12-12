package app.parchment.wear.views

import app.parchment.lib.api.ApiException
import app.parchment.lib.api.NetworkErrorKind
import app.parchment.lib.api.NetworkException
import app.parchment.lib.watch.VoiceMode
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchDestination
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchReply
import app.parchment.wear.lib.directions.RoutePlan
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.services.auth.DeviceCode
import app.parchment.wear.services.auth.DeviceCodeOutcome
import app.parchment.wear.services.auth.EmailResult
import app.parchment.wear.services.auth.SessionGrant
import app.parchment.wear.services.location.Here
import app.parchment.wear.stores.WatchStore
import app.parchment.wear.views.guidance.GuidanceViewModel
import app.parchment.wear.views.guidance.isPhoneAway
import app.parchment.wear.views.home.HomeViewModel
import app.parchment.wear.views.home.TravelTime
import app.parchment.wear.views.home.modeFor
import app.parchment.wear.views.home.timedPlaces
import app.parchment.wear.views.route.RouteError
import app.parchment.wear.views.route.RouteViewModel
import app.parchment.wear.views.route.StartOutcome
import app.parchment.wear.views.signin.SignInState
import app.parchment.wear.views.signin.SignInViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInViewModelTest {
    private val code = DeviceCode("d", "ABCDEF", "https://map.parchment.app/link", 5, 600)

    @Test
    fun aSignedOutPhoneIsOpenedToSignIn() = runTest {
        var opened = 0
        val model = SignInViewModel(this, { WatchReply(false, WatchError.signedOut) }, { opened++ }, { code }, { DeviceCodeOutcome.Expired }, {})
        model.signInOnPhone()
        advanceUntilIdle()
        assertEquals(SignInState.FinishOnPhone, model.state.value)
        assertEquals(1, opened)
    }

    @Test
    fun aSignedInPhoneIsntOpened() = runTest {
        var opened = 0
        val model = SignInViewModel(this, { WatchReply(true) }, { opened++ }, { code }, { DeviceCodeOutcome.Expired }, {})
        model.signInOnPhone()
        advanceUntilIdle()
        assertEquals(0, opened)
    }

    @Test
    fun aCodeShowsUntilApprovedThenAdoptsTheSession() = runTest {
        val approval = CompletableDeferred<DeviceCodeOutcome>()
        var adopted: SessionGrant? = null
        val model = SignInViewModel(this, { null }, {}, { code }, { approval.await() }, { adopted = it })
        model.useCode()
        advanceUntilIdle()
        assertEquals(SignInState.Code(code), model.state.value)
        approval.complete(DeviceCodeOutcome.Approved(SessionGrant("t", "e", "s")))
        advanceUntilIdle()
        assertEquals("t", adopted?.token)
    }

    @Test
    fun expiryAndDenialOfferANewCode() = runTest {
        val expired = SignInViewModel(this, { null }, {}, { code }, { DeviceCodeOutcome.Expired }, {})
        expired.useCode()
        val denied = SignInViewModel(this, { null }, {}, { code }, { DeviceCodeOutcome.Denied }, {})
        denied.useCode()
        advanceUntilIdle()
        assertEquals(SignInState.Expired, expired.state.value)
        assertEquals(SignInState.Denied, denied.state.value)
    }

    @Test
    fun noServerIsAFailureAndBackCancels() = runTest {
        val failing = SignInViewModel(this, { null }, {}, { throw NetworkException(NetworkErrorKind.entries.first()) }, { DeviceCodeOutcome.Expired }, {})
        failing.useCode()
        advanceUntilIdle()
        assertEquals(SignInState.Failed, failing.state.value)
        failing.back()
        assertEquals(SignInState.Idle, failing.state.value)
    }

    private fun emailModel(scope: kotlinx.coroutines.CoroutineScope, send: EmailResult, verify: (String) -> EmailResult) =
        SignInViewModel(scope, { null }, {}, { code }, { DeviceCodeOutcome.Expired }, {}, { send }, { _, entered -> verify(entered) })

    @Test
    fun anEmailedCodeSignsInAndAWrongOneAsksAgain() = runTest {
        val tried = mutableListOf<String>()
        val model = emailModel(this, EmailResult.Ok) { entered -> tried += entered; if (entered == "12345678") EmailResult.Ok else EmailResult.WrongCode }
        model.emailEntered("  magellan@parchment.test ")
        advanceUntilIdle()
        assertEquals(SignInState.EmailCode("magellan@parchment.test"), model.state.value)
        model.codeEntered("1111 1111")
        advanceUntilIdle()
        assertEquals(SignInState.EmailCode("magellan@parchment.test", wrong = true), model.state.value)
        model.codeEntered("1234 5678")
        advanceUntilIdle()
        assertEquals(SignInState.Idle, model.state.value)
        assertEquals(listOf("11111111", "12345678"), tried)
    }

    @Test
    fun anUnknownAddressSaysSo() = runTest {
        val model = emailModel(this, EmailResult.NoAccount) { EmailResult.Ok }
        model.emailEntered("nobody@parchment.test")
        advanceUntilIdle()
        assertEquals(SignInState.NoAccount, model.state.value)
    }
}

class HomeViewModelTest {
    private val home = WatchPlace("h", "Home", 40.0, -73.0, kind = "home")
    private val work = WatchPlace("w", "Work", 40.1, -73.1, kind = "work")
    private val favourites = (1..8).map { WatchPlace("f$it", "Place $it", 40.0, -73.0) }
    private val context = WatchContext(frequents = listOf(home, work), favourites = favourites, lastModes = mapOf("h" to "cycling"))

    @Test
    fun frequentsAndSixFavouritesAreTimedInTheirLastMode() = runTest {
        val asked = mutableListOf<Pair<Double, TravelMode>>()
        val model = HomeViewModel(this, { Here(40.0, -73.0) }) { _, to, mode -> asked += to.lat to mode; 600.0 }
        model.refresh(context)
        advanceUntilIdle()
        assertEquals(8, asked.size)
        assertEquals(TravelTime(600.0, TravelMode.Biking), model.times.value["h"])
        assertEquals(TravelMode.Driving, model.times.value["w"]?.mode)
        assertNull(model.times.value["f7"])
        assertFalse(model.offline.value)
    }

    @Test
    fun noConnectionSaysSo() = runTest {
        val model = HomeViewModel(this, { Here(40.0, -73.0) }) { _, _, _ -> throw NetworkException(NetworkErrorKind.entries.first()) }
        model.refresh(context)
        advanceUntilIdle()
        assertTrue(model.offline.value)
        assertTrue(model.times.value.isEmpty())
    }

    @Test
    fun noPremiumMeansNoTimeButNotOffline() = runTest {
        val model = HomeViewModel(this, { Here(40.0, -73.0) }) { _, _, _ -> throw ApiException(403) }
        model.refresh(context)
        advanceUntilIdle()
        assertFalse(model.offline.value)
    }

    @Test
    fun withoutAFixNothingIsAsked() = runTest {
        var asked = 0
        val model = HomeViewModel(this, { null }) { _, _, _ -> asked++; 1.0 }
        model.refresh(context)
        advanceUntilIdle()
        assertEquals(0, asked)
    }

    @Test
    fun timedPlacesAndModes() {
        assertEquals(listOf("h", "w", "f1", "f2", "f3", "f4", "f5", "f6"), timedPlaces(context).map { it.id })
        assertEquals(TravelMode.Biking, modeFor(context, home))
        assertEquals(TravelMode.Driving, modeFor(null, home))
    }
}

class RouteViewModelTest {
    private val place = WatchPlace("h", "Home", 40.0, -73.0, kind = "home")
    private val plan = RoutePlan(840.0, null, null, emptyList(), null, emptyList())

    @Test
    fun plansInTheInitialModeAndReplansOnAnother() = runTest {
        val modes = mutableListOf<TravelMode>()
        val model = RouteViewModel(this, place, TravelMode.Walking, { Here(1.0, 2.0) }, { _, _, _, mode -> modes += mode; listOf(plan) }, { _, _ -> null })
        advanceUntilIdle()
        assertEquals(plan, model.ui.value.plan)
        model.select(TravelMode.Transit)
        advanceUntilIdle()
        assertEquals(listOf(TravelMode.Walking, TravelMode.Transit), modes)
        assertEquals(TravelMode.Transit, model.ui.value.mode)
        model.select(TravelMode.Transit)
        advanceUntilIdle()
        assertEquals(2, modes.size)
    }

    @Test
    fun noRouteAndNoConnectionAreTold() = runTest {
        val none = RouteViewModel(this, place, TravelMode.Walking, { Here(1.0, 2.0) }, { _, _, _, _ -> emptyList() }, { _, _ -> null })
        val offline = RouteViewModel(this, place, TravelMode.Walking, { Here(1.0, 2.0) }, { _, _, _, _ -> throw NetworkException(NetworkErrorKind.entries.first()) }, { _, _ -> null })
        advanceUntilIdle()
        assertEquals(RouteError.NoRoute, none.ui.value.error)
        assertEquals(RouteError.Offline, offline.ui.value.error)
    }

    @Test
    fun startSendsTheDestinationAndModeToThePhone() = runTest {
        var sent: Pair<WatchDestination, String>? = null
        val model = RouteViewModel(this, place, TravelMode.Biking, { Here(1.0, 2.0) }, { _, _, _, _ -> listOf(plan) }, { d, m -> sent = d to m; WatchReply(true) })
        advanceUntilIdle()
        assertEquals(StartOutcome.Started, model.start())
        assertEquals(WatchDestination("Home", 40.0, -73.0, "h") to "biking", sent)
    }

    @Test
    fun startGuidesTheChosenRoute() = runTest {
        val slower = plan.copy(durationSeconds = 1_020.0, via = "Tryon St")
        var started: RoutePlan? = null
        val model = RouteViewModel(
            this, place, TravelMode.Walking, { Here(1.0, 2.0) }, { _, _, _, _ -> listOf(plan, slower) }, { _, _ -> null },
            guidesHere = { true }, startHere = { p, _ -> started = p; true },
        )
        advanceUntilIdle()
        model.choose(1)
        model.choose(5)
        assertEquals(StartOutcome.Started, model.start())
        assertEquals(slower, started)
        model.select(TravelMode.Driving)
        advanceUntilIdle()
        assertEquals(0, model.ui.value.selected)
    }

    @Test
    fun aPhoneThatCantStartOrIsntThereNeedsThePhone() = runTest {
        val refused = RouteViewModel(this, place, TravelMode.Walking, { null }, { _, _, _, _ -> listOf(plan) }, { _, _ -> WatchReply(false, WatchError.needsPhone) })
        val away = RouteViewModel(this, place, TravelMode.Walking, { null }, { _, _, _, _ -> listOf(plan) }, { _, _ -> null })
        val failed = RouteViewModel(this, place, TravelMode.Walking, { null }, { _, _, _, _ -> listOf(plan) }, { _, _ -> WatchReply(false, WatchError.failed) })
        assertEquals(StartOutcome.NeedsPhone, refused.start())
        assertEquals(StartOutcome.NeedsPhone, away.start())
        assertEquals(StartOutcome.Failed, failed.start())
    }
}

class RouteStartHereTest {
    private val place = WatchPlace("h", "Home", 40.0, -73.0, kind = "home")
    private val plan = RoutePlan(840.0, null, null, emptyList(), null, emptyList())

    @Test
    fun startGuidesOnTheWatchWhenItShouldAndNeverAsksThePhone() = runTest {
        var started: Pair<RoutePlan, String>? = null
        var asked = false
        val model = RouteViewModel(
            this, place, TravelMode.Walking, { Here(1.0, 2.0) }, { _, _, _, _ -> listOf(plan) }, { _, _ -> asked = true; null },
            guidesHere = { it == "walking" },
            startHere = { p, name -> started = p to name; true },
        )
        advanceUntilIdle()
        assertEquals(StartOutcome.Started, model.start())
        assertEquals(plan to "Home", started)
        assertFalse(asked)
    }

    @Test
    fun startOnTheWatchWaitsForPreciseLocation() = runTest {
        val model = RouteViewModel(
            this, place, TravelMode.Walking, { Here(1.0, 2.0) }, { _, _, _, _ -> listOf(plan) }, { _, _ -> null },
            guidesHere = { true }, startHere = { _, _ -> true }, preciseLocation = { false },
        )
        advanceUntilIdle()
        assertEquals(StartOutcome.NeedsLocation, model.start())
    }
}

class GuidanceViewModelTest {
    private fun received(atMs: Long, active: Boolean = true, arrived: Boolean = false) =
        WatchStore.Received(WatchGuidanceState(active = active, arrived = arrived, headline = "Main St", sentAt = atMs), atMs)

    @Test
    fun ninetySecondsWithoutAStateIsPhoneAway() {
        assertFalse(isPhoneAway(received(0), 90_000))
        assertTrue(isPhoneAway(received(0), 90_001))
        assertFalse(isPhoneAway(received(0, arrived = true), 200_000))
        assertFalse(isPhoneAway(null, 200_000))
    }

    @Test
    fun muteAndEndSendThePhonesOwnCommands() = runTest {
        val sent = mutableListOf<WatchCommand>()
        val model = GuidanceViewModel(this, { sent += it; WatchReply(true) })
        model.setMuted(true)
        model.end()
        advanceUntilIdle()
        assertEquals(listOf(WatchCommand.SetMuted(true), WatchCommand.EndGuidance), sent)
    }

    @Test
    fun whileTheWatchGuidesMuteAndEndStayOnTheWatch() = runTest {
        val sent = mutableListOf<WatchCommand>()
        val calls = mutableListOf<String>()
        val local = object : GuidanceViewModel.LocalControls {
            override val active = true
            override fun toggleMute() { calls += "mute" }
            override fun end() { calls += "end" }
            override fun setVoice(voice: VoiceMode) { calls += voice.name }
        }
        val model = GuidanceViewModel(this, { sent += it; WatchReply(true) }, local)
        model.setMuted(true)
        model.setVoice(VoiceMode.all)
        model.end()
        advanceUntilIdle()
        assertEquals(listOf("mute", "all", "end"), calls)
        assertTrue(sent.isEmpty())
    }
}
