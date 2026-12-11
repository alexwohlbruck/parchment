package app.parchment.lib.identity

// The `POST /users/me/revocations/flush` body (the web's revocations.service.ts).

data class RevocationItem(val peerHandle: String, val signature: String, val nonce: String, val timestamp: String, val messageVersion: Int = 1)

object Revocations {
    /** One `RELATIONSHIP_REVOKE` per queued peer, signed with the current key. */
    fun items(
        peers: List<String>,
        from: String,
        signingPrivateKey: ByteArray,
        random: RandomSource = RandomSource.Secure,
        now: Long = System.currentTimeMillis(),
    ): List<RevocationItem> = peers.map { peer ->
        val envelope = Federation.sign(FederationMessage.RELATIONSHIP_REVOKE, from, peer, signingPrivateKey = signingPrivateKey, random = random, now = now)
        RevocationItem(peer, envelope.signature, envelope.nonce, envelope.timestamp)
    }
}
