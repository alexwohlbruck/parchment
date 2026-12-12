package app.parchment.wear.views.signin

import app.parchment.lib.watch.WatchReply
import app.parchment.wear.services.auth.EmailResult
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
    /** Sending the email code, or checking the one typed. */
    data object Working : SignInState
    data class EmailCode(val email: String, val wrong: Boolean = false) : SignInState
    data object NoAccount : SignInState
}

/** The signed-out screen's three ways in (31a, 31j): from the phone, a code entered at `/link`, or an emailed code. */
class SignInViewModel(
    private val scope: CoroutineScope,
    private val requestFromPhone: suspend () -> WatchReply?,
    private val openOnPhone: () -> Unit,
    private val requestCode: suspend () -> DeviceCode,
    private val awaitCode: suspend (DeviceCode) -> DeviceCodeOutcome,
    private val adopt: (SessionGrant) -> Unit,
    private val sendEmailCode: suspend (String) -> EmailResult = { EmailResult.Failed },
    private val verifyEmailCode: suspend (String, String) -> EmailResult = { _, _ -> EmailResult.Failed },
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

    /** The address from the system input; the server emails it a code. */
    fun emailEntered(email: String) = run {
        val address = email.trim()
        if (address.isEmpty()) return@run
        _state.value = SignInState.Working
        _state.value = when (sendEmailCode(address)) {
            EmailResult.Ok -> SignInState.EmailCode(address)
            EmailResult.NoAccount -> SignInState.NoAccount
            EmailResult.WrongCode, EmailResult.Failed -> SignInState.Failed
        }
    }

    /** The emailed code; a session arrives on its own once it's right. */
    fun codeEntered(code: String) = run {
        val waiting = _state.value as? SignInState.EmailCode ?: return@run
        val digits = code.filter(Char::isLetterOrDigit)
        if (digits.isEmpty()) return@run
        _state.value = SignInState.Working
        _state.value = when (verifyEmailCode(waiting.email, digits)) {
            EmailResult.Ok -> SignInState.Idle
            EmailResult.WrongCode -> waiting.copy(wrong = true)
            EmailResult.NoAccount -> SignInState.NoAccount
            EmailResult.Failed -> SignInState.Failed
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
