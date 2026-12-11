package app.parchment.lib.identity

// The web's lib/identity/metadata-crypto.ts: one user metadata field under the metadata key.

object MetadataCrypto {
    private fun aad(userId: String, fieldName: String) =
        Aad(userId, "user-metadata", fieldName, KeyDerivation.METADATA_KEY_CONTEXT)

    fun seal(plaintext: String, seed: ByteArray, userId: String, fieldName: String, random: RandomSource = RandomSource.Secure): String =
        CryptoEnvelope.sealString(plaintext, KeyDerivation.metadataKey(seed), aad(userId, fieldName), random)

    fun open(envelope: String, seed: ByteArray, userId: String, fieldName: String): String =
        CryptoEnvelope.openString(envelope, KeyDerivation.metadataKey(seed), aad(userId, fieldName))
}
