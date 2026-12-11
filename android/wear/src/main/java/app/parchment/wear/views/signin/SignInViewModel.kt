package app.parchment.wear.views.signin

import app.parchment.lib.watch.WatchReply
import app.parchment.wear.services.auth.DeviceCode
import app.parchment.wear.services.auth.DeviceCodeOutcome
import app.parchment.wear.services.auth.SessionGrant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SignInState {
    data object Idle : SignInState
    /** Asked the phone; the session arrives on its own once the phone has one to give. */
    data object FinishOnPhone : SignInState
    data object RequestingCode : SignInState
    data class Code(val code: DeviceCode) : SignInState
    data object Expired : SignInState
    data object Denied : SignInState
    data object Failed : SignInState
}

/** The signed-out screen's two ways in (31a *Sign-in*): from the phone, or with a code entered at `/link`. */
class SignInViewModel(
    private val scope: CoroutineScope,
    private val requestFromPhone: suspend () -> WatchReply?,
    private val openOnPhone: () -> Unit,
    private val requestCode: suspend () -> DeviceCode,
    private val awaitCode: suspend (DeviceCode) -> DeviceCodeOutcome,
    private val adopt: (SessionGrant) -> Unit,
    initial: SignInState = SignInState.Idle,
) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<SignInState> = _state.asStateFlow()
    private var job: Job? = null

    /** A signed-in phone answers with a session; a signed-out or unreachable one is opened to its sign-in. */
    fun signInOnPhone() = run {
        _state.value = SignInState.FinishOnPhone
        val reply = requestFromPhone()
        if (reply?.ok != true) openOnPhone()
    }

    fun useCode() = run {
        _state.value = SignInState.RequestingCode
        val code = runCatching { requestCode() }.getOrElse {
            _state.value = SignInState.Failed
            return@run
        }
        _state.value = SignInState.Code(code)
        _state.value = when (val outcome = awaitCode(code)) {
            is DeviceCodeOutcome.Approved -> SignInState.Idle.also { adopt(outcome.grant) }
            DeviceCodeOutcome.Expired -> SignInState.Expired
            DeviceCodeOutcome.Denied -> SignInState.Denied
        }
    }

    fun back() {
        job?.cancel()
        _state.value = SignInState.Idle
    }

    private fun run(block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { block() }
    }
}
