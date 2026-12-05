package app.parchment.components.ui

import android.content.res.Resources
import app.parchment.R
import app.parchment.lib.api.ApiException
import java.io.InterruptedIOException
import java.io.IOException

/** What to tell the user about a failed request, as the web's error toasts do. */
fun errorMessage(error: Throwable, resources: Resources): String = when (error) {
    is ApiException -> error.serverMessage ?: resources.getString(R.string.error_unknown)
    is InterruptedIOException -> resources.getString(R.string.error_timeout)
    is IOException -> resources.getString(R.string.error_network)
    else -> resources.getString(R.string.error_unknown)
}
