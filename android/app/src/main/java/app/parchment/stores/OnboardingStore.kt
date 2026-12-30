package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.identity.PasskeyDomain
import app.parchment.lib.onboarding.OnboardingStep
import app.parchment.services.subscription.SubscriptionService
import app.parchment.services.user.UserService
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.identity.IdentityStore
import app.parchment.stores.integrations.IntegrationsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant

/** The first-run setup's place, kept per server and user so a relaunch resumes it (`OnboardingDialog.vue`). */
class OnboardingStore(
    scope: CoroutineScope,
    private val storage: PreferenceStorage,
    private val auth: AuthStore,
    private val servers: ServerStore,
    private val identity: IdentityStore,
    integrations: IntegrationsStore,
    private val users: UserService,
    private val subscriptions: SubscriptionService,
) {
    /** A debug launch's step: it also puts the words and passkey steps in, whatever the server says. */
    var preview: OnboardingStep? = null

    private val _current = MutableStateFlow(OnboardingStep.Welcome)
    val current: StateFlow<OnboardingStep> = _current.asStateFlow()

    private val _finishing = MutableStateFlow(false)
    val finishing: StateFlow<Boolean> = _finishing.asStateFlow()

    /** Set once onboarding gives way to the map, so a preview launch doesn't open it again. */
    private val _finishedHere = MutableStateFlow(false)
    val finishedHere: StateFlow<Boolean> = _finishedHere.asStateFlow()

    /** The integrations step, for a subscriber on a server that bills; null until asked. */
    private val integrationsOffered = MutableStateFlow<Boolean?>(null)

    val steps: StateFlow<List<OnboardingStep>> = combine(identity.state, servers.selected, integrationsOffered) { state, server, offered ->
        val forced = preview == OnboardingStep.RecoveryKey || preview == OnboardingStep.Passkey
        OnboardingStep.steps(
            needsKeys = forced || state.status == IdentityStatus.NeedsSetup,
            passkeysOffered = forced || PasskeyDomain.isLinked(server),
            integrationsOffered = offered == true || preview == OnboardingStep.Integrations,
        )
    }.stateIn(scope, SharingStarted.Eagerly, OnboardingStep.steps(needsKeys = false, passkeysOffered = false))

    val osmConnected: StateFlow<Boolean> = integrations.records.map { IntegrationsStore.osmDisplayName(it) != null }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private var restoredFor: String? = null

    /** Asks once whether the integrations step belongs, before the saved step is resumed. */
    suspend fun loadIntegrationsOffer() {
        if (integrationsOffered.value == null) integrationsOffered.value = subscriptions.isSubscriber()
    }

    /** Resumes the saved step once per account, after the identity says whether the words step belongs. */
    fun restore() {
        preview?.let {
            if (restoredFor == null) _current.value = it
            restoredFor = it.id
            return
        }
        val key = storageKey() ?: return
        if (restoredFor == key || identity.state.value.status == IdentityStatus.Loading || integrationsOffered.value == null) return
        restoredFor = key
        val steps = steps.value
        _current.value = steps[OnboardingStep.resumeIndex(storage.read(stringPreferencesKey(key)), steps)]
    }

    fun show(step: OnboardingStep) {
        _current.value = step
        storageKey()?.let { storage.set(stringPreferencesKey(it), step.id) }
    }

    fun back() {
        val steps = steps.value
        val i = steps.indexOf(_current.value)
        if (i > 0) show(steps[i - 1])
    }

    /** Moves on, or finishes after the last step. */
    suspend fun advance() {
        val steps = steps.value
        val i = steps.indexOf(_current.value)
        if (i in 0 until steps.lastIndex) show(steps[i + 1]) else finish()
    }

    private suspend fun finish() {
        if (_finishing.value) return
        _finishing.value = true
        val timestamp = try {
            users.completeOnboarding()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Instant.now().toString()
        }
        storageKey()?.let { key -> storage.update { it.remove(stringPreferencesKey(key)) } }
        restoredFor = null
        _current.value = OnboardingStep.Welcome
        _finishedHere.value = true
        auth.completeOnboarding(timestamp)
        _finishing.value = false
    }

    private fun storageKey(): String? = auth.me.value?.let { "onboarding-step:${servers.selected.value}:${it.id}" }
}
