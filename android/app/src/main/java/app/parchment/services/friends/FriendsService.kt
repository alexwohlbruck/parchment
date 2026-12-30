package app.parchment.services.friends

import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.SignedFederationEnvelope
import app.parchment.types.FriendInvitation
import app.parchment.types.FriendInvitations
import app.parchment.types.Friendship
import app.parchment.types.Friendships
import app.parchment.types.KeySyncResults
import app.parchment.types.RemoteUserInfo
import app.parchment.types.SentInvitation
import java.net.URLEncoder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The web's friends.service.ts. Every friendship action carries the user's own signed federation envelope. */
class FriendsService(private val api: ApiClient) {
    suspend fun friends(server: String): List<Friendship> = api.get<Friendships>("friends", server).friends

    suspend fun invitations(server: String, direction: String): List<FriendInvitation> =
        api.get<FriendInvitations>("friends/invitations?direction=$direction", server).invitations

    suspend fun invite(server: String, handle: String, envelope: SignedFederationEnvelope): FriendInvitation =
        api.post<SentInvitation>("friends/invite", body(envelope) { put("handle", handle) }, server).invitation

    suspend fun accept(server: String, invitationId: String, envelope: SignedFederationEnvelope) {
        api.send("POST", "friends/invitations/$invitationId/accept", body(envelope), server)
    }

    suspend fun reject(server: String, invitationId: String, envelope: SignedFederationEnvelope?) {
        api.send("POST", "friends/invitations/$invitationId/reject", envelope?.let(::body) ?: "{}", server)
    }

    suspend fun cancel(server: String, invitationId: String) {
        api.send("DELETE", "friends/invitations/$invitationId", server = server)
    }

    /** Without a signature the server queues the revocation for the next flush. */
    suspend fun remove(server: String, handle: String, revoke: SignedFederationEnvelope?) {
        val query = revoke?.let {
            "?revoke_signature=${encode(it.signature)}&revoke_nonce=${encode(it.nonce)}&revoke_timestamp=${encode(it.timestamp)}"
        }.orEmpty()
        api.send("DELETE", "friends/${encode(handle)}$query", server = server)
    }

    suspend fun resolve(server: String, handle: String): RemoteUserInfo = api.get("friends/resolve/${encode(handle)}", server)

    /** True when any friend's keys changed on the server. */
    suspend fun syncKeys(server: String): Boolean = api.post<KeySyncResults>("friends/sync-keys", "{}", server).results.any { it.updated }

    private fun body(envelope: SignedFederationEnvelope, extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
        extra()
        put("signature", envelope.signature)
        put("nonce", envelope.nonce)
        put("timestamp", envelope.timestamp)
    }.toString()

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("%40", "@")
}
