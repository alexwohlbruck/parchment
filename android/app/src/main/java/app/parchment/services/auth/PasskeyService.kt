package app.parchment.services.auth

import android.app.Activity
import android.content.MutableContextWrapper
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException

/** The platform passkey ceremonies, through Credential Manager. */
class PasskeyService {
    /** The assertion JSON, or null when the user cancels. */
    suspend fun authenticate(activity: Activity, optionsJson: String): String? {
        val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(optionsJson)))
        return try {
            val response = CredentialManager.create(activity).getCredential(MutableContextWrapper(activity), request)
            (response.credential as? PublicKeyCredential)?.authenticationResponseJson
        } catch (_: GetCredentialCancellationException) {
            null
        }
    }

    /** The registration JSON, or null when the user cancels. */
    suspend fun register(activity: Activity, optionsJson: String): String? = try {
        val response = CredentialManager.create(activity)
            .createCredential(MutableContextWrapper(activity), CreatePublicKeyCredentialRequest(optionsJson))
        (response as CreatePublicKeyCredentialResponse).registrationResponseJson
    } catch (_: CreateCredentialCancellationException) {
        null
    }
}
