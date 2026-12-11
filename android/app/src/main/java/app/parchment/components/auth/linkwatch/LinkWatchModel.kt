package app.parchment.components.auth.linkwatch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.api.ApiException
import app.parchment.services.auth.DeviceCodeRequest
import app.parchment.services.auth.DeviceCodeService
import kotlinx.coroutines.CancellationException

/** `LinkWatch.vue`: enter the code a watch shows, see which watch is asking, then sign it in or turn it away. */
class LinkWatchModel(private val service: DeviceCodeService, code: String? = null) {
    sealed interface Phase {
        data object Entering : Phase
        data class Confirming(val request: DeviceCodeRequest) : Phase
        data object Done : Phase
    }

    /** [Invalid] covers wrong, expired and used codes: the server answers 404 for all three. */
    enum class Failure(val key: String) {
        Invalid("watch.link.invalid"),
        TooMany("watch.link.tooMany"),
        Failed("watch.link.failed"),
    }

    var code by mutableStateOf(normalize(code.orEmpty()))
        private set
    var phase by mutableStateOf<Phase>(Phase.Entering)
        private set
    var failure by mutableStateOf<Failure?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    val complete get() = code.length == CODE_LENGTH

    fun type(text: String) {
        code = normalize(text)
    }

    suspend fun lookUp() {
        if (!complete || busy) return
        busy = true
        failure = null
        try {
            phase = Phase.Confirming(service.describe(code))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = failure(e, Failure.Invalid)
        } finally {
            busy = false
        }
    }

    suspend fun approve() {
        if (phase !is Phase.Confirming || busy) return
        busy = true
        try {
            service.approve(code)
            phase = Phase.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = failure(e, Failure.Failed)
            reset()
        } finally {
            busy = false
        }
    }

    /** Best effort: the code expires on its own if the server can't be told. */
    suspend fun decline() {
        if (phase !is Phase.Confirming || busy) return
        busy = true
        try {
            service.deny(code)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            busy = false
            reset()
        }
    }

    private fun reset() {
        phase = Phase.Entering
        code = ""
    }

    companion object {
        const val CODE_LENGTH = 6

        /** Spaces, dashes and case are ignored, as the server ignores them. */
        fun normalize(code: String): String =
            code.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(CODE_LENGTH)

        private fun failure(e: Exception, otherwise: Failure) = when ((e as? ApiException)?.status) {
            404 -> Failure.Invalid
            429 -> Failure.TooMany
            else -> otherwise
        }
    }
}
