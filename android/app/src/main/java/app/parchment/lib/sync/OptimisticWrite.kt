package app.parchment.lib.sync

import kotlinx.coroutines.CancellationException

/**
 * The web's `setArchived` pattern: [apply] the change, run [request], then [applyAnswer] on success. On
 * failure [restore] puts [snapshot] back and the error is rethrown for the caller to show.
 */
suspend fun <S, R> optimisticWrite(
    snapshot: S,
    apply: () -> Unit,
    request: suspend () -> R,
    restore: (S) -> Unit,
    applyAnswer: (R) -> Unit = {},
): R {
    apply()
    val answer = try {
        request()
    } catch (e: CancellationException) {
        restore(snapshot)
        throw e
    } catch (e: Exception) {
        restore(snapshot)
        throw e
    }
    applyAnswer(answer)
    return answer
}
