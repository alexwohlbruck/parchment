package app.parchment.components.place.reviews

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.parchment.LocalAppContainer
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.place.reviews.MangroveSubject
import app.parchment.services.place.MangroveProvider
import app.parchment.services.place.MangroveRefusedException
import app.parchment.services.place.MangroveReviewService
import app.parchment.services.place.MangroveSession
import app.parchment.services.place.MangroveSignInFlow
import app.parchment.services.place.OwnReview
import app.parchment.services.place.ReviewInput
import app.parchment.stores.place.MangroveStore
import app.parchment.types.Place
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonPrimitive

/** Who may write: Mangrove's signer is configured with its `reviews` capability on, and the place can be named. */
fun mangroveClientId(integrations: List<ConfiguredIntegration>): String? {
    val mangrove = integrations.firstOrNull { it.integrationId == "mangrove" }?.takeIf { it.isActive("reviews") } ?: return null
    return (mangrove.config?.get("signerClientId") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
}

fun mangroveSubject(place: Place): String? {
    val name = place.name?.value?.takeIf { it.isNotEmpty() } ?: return null
    val center = place.geometry?.value?.center ?: return null
    return MangroveSubject.subject(name, center.lat, center.lng)
}

fun canReview(place: Place, clientId: String?): Boolean = clientId != null && place.externalIds["osm"] != null && mangroveSubject(place) != null

/** `useMangroveReview`: the person's Mangrove review of a place, and the means to change it. */
class MangroveReviewState(
    private val store: MangroveStore,
    private val service: MangroveReviewService,
    private val signInFlow: MangroveSignInFlow,
) {
    enum class Outcome { Done, NeedsSignIn, Expired, Failed }

    private class SessionRequired : Exception()

    var ownReview by mutableStateOf<OwnReview?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    var signingIn by mutableStateOf(false)
        private set

    /** The post, update or delete waiting on the person to sign in. */
    var pending by mutableStateOf<(suspend () -> Unit)?>(null)
        private set

    private var place: Place? = null
    private var clientId: String? = null

    val accountName: String? get() = store.session.value?.accountName

    suspend fun refresh(place: Place, clientId: String?) {
        this.place = place
        this.clientId = clientId
        ownReview = null
        val sub = mangroveSubject(place)?.takeIf { canReview(place, clientId) } ?: return
        val author = store.session.value ?: return
        val review = runCatching { service.ownReview(author.publicKey, author.did, sub) }.getOrNull()
        if (this.place?.id == place.id) ownReview = review
    }

    suspend fun save(input: ReviewInput): Outcome {
        val place = place ?: return Outcome.Failed
        val sub = mangroveSubject(place) ?: return Outcome.Failed
        val existing = ownReview
        return run { session ->
            service.save(session, sub, input.copy(osmId = place.externalIds["osm"]), existing)
            refresh(place, clientId)
        }
    }

    suspend fun remove(): Outcome {
        val review = ownReview ?: return Outcome.Done
        return run { session ->
            service.delete(session, review.signature)
            ownReview = null
        }
    }

    /** Runs a signed action, holding it for a sign-in when there's no session or the signer has expired it. */
    private suspend fun run(action: suspend (MangroveSession) -> Unit): Outcome {
        val attempt: suspend () -> Unit = {
            val session = store.activeSession ?: throw SessionRequired()
            saving = true
            try {
                action(session)
            } catch (e: MangroveRefusedException) {
                if (e.status != 401) throw e
                store.expire()
                throw SessionRequired()
            } finally {
                saving = false
            }
        }
        if (store.activeSession == null) {
            pending = attempt
            return Outcome.NeedsSignIn
        }
        return try {
            attempt()
            Outcome.Done
        } catch (e: CancellationException) {
            throw e
        } catch (_: SessionRequired) {
            pending = attempt
            Outcome.Expired
        } catch (_: Exception) {
            Outcome.Failed
        }
    }

    /** Signs in through the signer, then runs the held action. Null when the person came back without signing in. */
    suspend fun signIn(provider: MangroveProvider, clientId: String, open: (String) -> Unit): Outcome? {
        val state = UUID.randomUUID().toString()
        signingIn = true
        try {
            val url = MangroveReviewService.loginUrl(clientId, provider, state)
            val callback = signInFlow.authenticate { open(url) } ?: return null
            val result = MangroveReviewService.parseCallback(callback)?.takeIf { it.state == state } ?: return Outcome.Failed
            store.set(service.session(result))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Outcome.Failed
        } finally {
            signingIn = false
        }
        place?.let { refresh(it, this.clientId) }
        val action = pending ?: return Outcome.Done
        pending = null
        return try {
            action()
            Outcome.Done
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Outcome.Failed
        }
    }

    fun cancelPending() {
        pending = null
    }
}

@Composable
fun rememberMangroveReviewState(): MangroveReviewState {
    val container = LocalAppContainer.current
    return remember { MangroveReviewState(container.mangroveStore, container.mangroveReviewService, container.mangroveSignIn) }
}
