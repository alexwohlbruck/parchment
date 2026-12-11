package app.parchment.lib.api

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CancellationException

// The web's lib/network-errors.ts.

enum class NetworkErrorKind {
    Offline, Unreachable, Timeout, Client, Server, Cancelled, Unknown;

    /** The network or the server is the problem: retry later. */
    val isRetriable: Boolean get() = this == Offline || this == Unreachable || this == Timeout
}

/** A request that never got an answer, stamped with why. */
class NetworkException(val kind: NetworkErrorKind, cause: Throwable? = null) : IOException(kind.name, cause)

/** A GET suppressed because the app is offline. */
class OfflineRequestException : IOException("You're offline")

/** The kind stamped on [error], or classified now. [pathAvailable] is false while connectivity is `offline`. */
fun networkErrorKind(error: Throwable, pathAvailable: Boolean = true): NetworkErrorKind = when (error) {
    is NetworkException -> error.kind
    is OfflineRequestException -> NetworkErrorKind.Offline
    is ApiException -> if (error.status >= 500) NetworkErrorKind.Server else if (error.status >= 400) NetworkErrorKind.Client else NetworkErrorKind.Unknown
    is CancellationException -> NetworkErrorKind.Cancelled
    is IOException -> when {
        !pathAvailable -> NetworkErrorKind.Offline
        error is ConnectException || error is UnknownHostException || error is SSLHandshakeException -> NetworkErrorKind.Unreachable
        error is SocketTimeoutException || error is InterruptedIOException -> NetworkErrorKind.Timeout
        else -> NetworkErrorKind.Unknown
    }
    else -> NetworkErrorKind.Unknown
}
