package app.parchment.services.place

import app.parchment.lib.place.reviews.MangroveSubject
import app.parchment.lib.web.WebLink
import java.io.IOException
import java.net.URLDecoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** The person's session with Mangrove's signer, which holds their key and signs for them. */
@Serializable
data class MangroveSession(
    val token: String,
    val reviewerId: String,
    val did: String? = null,
    /** PEM public key the signer signs with; identifies the reviewer's reviews. */
    val publicKey: String,
    /** Display name at the login provider, offered as the review's nickname. */
    val accountName: String? = null,
    /** Epoch ms. */
    val expiresAt: Long,
)

enum class MangroveProvider(val id: String) { Osm("osm"), Bluesky("bluesky"), Google("google"), GitHub("github"), Passkey("passkey") }

/** The person's latest review of a place. */
data class OwnReview(
    /** Signature of the original review, which edits and deletes must target. */
    val signature: String,
    /** 0–100, as Mangrove stores it. */
    val rating: Int,
    val opinion: String,
    val nickname: String? = null,
)

data class ReviewInput(val rating: Int, val opinion: String, val nickname: String, val osmId: String? = null)

data class MangroveCallback(val token: String, val reviewerId: String, val did: String?, val state: String?)

/** A request the signer or the review API refused, with its status. */
class MangroveRefusedException(val status: Int) : IOException("Mangrove refused the request ($status)")

/**
 * `services/place/mangrove-review.service.ts`, as plain HTTP from the `mangrove-reviews` package's signer and reviewer
 * calls. There's no private key on the device: the signer signs.
 */
class MangroveReviewService(
    private val http: OkHttpClient,
    private val signer: String = SIGNER,
    private val api: String = API,
) {
    @Serializable
    private data class Account(@SerialName("public_key") val publicKey: String, val did: String? = null, @SerialName("account_name") val accountName: String? = null)

    @Serializable
    private data class Signed(val jwt: String)

    @Serializable
    private data class ReviewsResponse(val reviews: List<Item> = emptyList()) {
        @Serializable
        data class Item(val signature: String, val payload: Body)

        @Serializable
        data class Body(val sub: String, val action: String? = null, val rating: Double? = null, val opinion: String? = null, val metadata: Metadata? = null)

        @Serializable
        data class Metadata(val nickname: String? = null)
    }

    /** Completes a sign-in from the signer's callback: the account's key and name, and a 24-hour session. */
    suspend fun session(callback: MangroveCallback, now: Long = System.currentTimeMillis()): MangroveSession {
        val account = json.decodeFromString<Account>(request("$signer/account", "POST", buildJsonObject { put("session_token", callback.token) }))
        return MangroveSession(callback.token, callback.reviewerId, account.did ?: callback.did, account.publicKey, account.accountName, now + SESSION_LIFETIME_MS)
    }

    suspend fun revoke(session: MangroveSession) {
        runCatching { request("$signer/auth/revoke", "POST", buildJsonObject { put("session_token", session.token) }) }
    }

    suspend fun ownReview(publicKey: String, did: String?, sub: String): OwnReview? {
        val author = if (did != null) "did" to did else "kid" to publicKey
        val url = WebLink.build("$api/reviews", listOf("sub" to MangroveSubject.escapeGeo(sub), author))
        val latest = json.decodeFromString<ReviewsResponse>(request(url, "GET")).reviews.firstOrNull() ?: return null
        val payload = latest.payload
        return OwnReview(
            MangroveSubject.originalSignature(latest.signature, payload.sub, payload.action),
            (payload.rating ?: 0.0).toInt(), payload.opinion.orEmpty(), payload.metadata?.nickname,
        )
    }

    suspend fun save(session: MangroveSession, sub: String, input: ReviewInput, existing: OwnReview?) {
        val review = buildJsonObject {
            if (existing != null) {
                put("sub", "$MARESI${existing.signature}")
                put("action", "edit")
            } else {
                put("sub", sub)
            }
            put("rating", input.rating)
            input.opinion.trim().takeIf { it.isNotEmpty() }?.let { put("opinion", it) }
            putJsonObject("metadata") {
                put("client_id", CLIENT_ID)
                input.nickname.trim().takeIf { it.isNotEmpty() }?.let { put("nickname", it) }
                input.osmId?.let { put("osm_id", it) }
            }
        }
        signAndSubmit(session, review)
    }

    suspend fun delete(session: MangroveSession, signature: String) = signAndSubmit(
        session,
        buildJsonObject {
            put("sub", "$MARESI$signature")
            put("action", "delete")
        },
    )

    private suspend fun signAndSubmit(session: MangroveSession, review: JsonObject) {
        val body = buildJsonObject {
            put("session_token", session.token)
            put("review", review)
        }
        val signed = json.decodeFromString<Signed>(request("$signer/reviews/sign", "POST", body))
        request("$api/submit/${signed.jwt}", "PUT")
    }

    /** The reply's body; a refused request throws its status. */
    private suspend fun request(url: String, method: String, body: JsonObject? = null): String {
        val requestBody = body?.toString()?.toRequestBody(JSON) ?: if (method == "PUT") ByteArray(0).toRequestBody(null) else null
        val call = http.newCall(Request.Builder().url(url).header("Accept", "application/json").method(method, requestBody).build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) = response.use {
                    if (it.isSuccessful) continuation.resume(it.body.string()) else continuation.resumeWithException(MangroveRefusedException(it.code))
                }
            })
        }
    }

    companion object {
        const val SIGNER = "https://signer.mangrove.reviews"
        const val API = "https://api.mangrove.reviews"
        const val CLIENT_ID = "https://parchment.app"
        /** The web's static callback page, opened in the app through its App Link. */
        const val CALLBACK_HOST = "map.parchment.app"
        const val CALLBACK_PATH = "/oauth/mangrove.html"
        const val SESSION_LIFETIME_MS = 24 * 60 * 60 * 1000L
        private const val MARESI = "urn:maresi:"
        private val JSON = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        /** The signer's login page for a provider; it returns to the callback with the session in the fragment. */
        fun loginUrl(clientId: String, provider: MangroveProvider, state: String): String = WebLink.build(
            "$SIGNER/auth/login",
            listOf("client_id" to clientId, "redirect_uri" to "https://$CALLBACK_HOST$CALLBACK_PATH", "provider" to provider.id, "state" to state),
        )

        fun isCallback(url: String): Boolean = url.startsWith("https://$CALLBACK_HOST$CALLBACK_PATH")

        /** The session, reviewer, DID and state in a callback URL's fragment. */
        fun parseCallback(url: String): MangroveCallback? {
            val fragment = url.substringAfter('#', "").takeIf { it.isNotEmpty() } ?: return null
            val values = fragment.split('&').associate { pair ->
                URLDecoder.decode(pair.substringBefore('='), Charsets.UTF_8.name()) to URLDecoder.decode(pair.substringAfter('=', ""), Charsets.UTF_8.name())
            }.filterValues { it.isNotEmpty() }
            val token = values["session_token"] ?: return null
            val reviewer = values["reviewer_id"] ?: return null
            return MangroveCallback(token, reviewer, values["did"], values["state"])
        }
    }
}
