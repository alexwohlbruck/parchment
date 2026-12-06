package app.parchment.lib.identity

// The seed at rest on this device, as the web's lib/identity/key-storage.ts wraps it.

object SeedWrap {
    private const val CONTEXT = "parchment-seed-wrap-v1"

    /** [wrapSecret] is the server's per-device secret (`GET /users/me/devices/:deviceId/wrap-secret`), decoded. */
    fun key(wrapSecret: ByteArray): ByteArray = hkdf(wrapSecret, CONTEXT)

    private fun aad(deviceId: String) = Aad(deviceId, "seed-wrap", "local", CONTEXT)

    /** The plaintext is the raw 32 seed bytes. */
    fun seal(seed: ByteArray, wrapSecret: ByteArray, deviceId: String, random: RandomSource = RandomSource.Secure): ByteArray =
        CryptoEnvelope.seal(seed, key(wrapSecret), aad(deviceId), random)

    /** Throws [EnvelopeException] when the secret was rotated or the envelope is damaged. */
    fun open(envelope: ByteArray, wrapSecret: ByteArray, deviceId: String): ByteArray {
        val seed = CryptoEnvelope.open(envelope, key(wrapSecret), aad(deviceId))
        if (seed.size != KeyDerivation.SEED_BYTES) throw EnvelopeException("Unwrapped seed has wrong length: ${seed.size}")
        return seed
    }
}
