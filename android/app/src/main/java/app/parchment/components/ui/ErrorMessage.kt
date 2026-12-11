package app.parchment.components.ui

import android.content.res.Resources
import app.parchment.R
import app.parchment.lib.api.ApiException
import app.parchment.lib.i18n.t
import java.io.InterruptedIOException
import java.io.IOException

/** What to tell the user about a failed request, as the web's error toasts do. */
fun errorMessage(error: Throwable, resources: Resources): String = when (error) {
    is ApiException -> error.serverMessage ?: resources.getString(R.string.messages__unknownError)
    is InterruptedIOException ->
        resources.getString(R.string.messages__error__timeout__title) + "\n" + resources.getString(R.string.messages__error__timeout__description)
    is IOException -> networkErrorMessage(resources)
    else -> resources.getString(R.string.messages__unknownError)
}

/** The network error's title, with the web's description under it (`getErrorMessage`). */
fun networkErrorMessage(resources: Resources): String =
    resources.getString(R.string.messages__error__network__title) + "\n" +
        resources.t(R.string.messages__error__network__description, mapOf("appName" to resources.getString(R.string.app_name)))
