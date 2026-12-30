package app.parchment.lib.identity

import com.google.crypto.tink.subtle.X25519

// The static-DH half of the web's lib/identity/friend-encryption.ts. ECIES v2 comes with Friends.

/** The sealed pair: base64 ciphertext plus tag, and a base64 12-byte nonce, with no AAD. */
data class SealedPair(val ciphertext: String, val nonce: String)

object FriendEncryption {
    const val DEFAULT_CONTEXT = "parchment-share-v1"

    fun sharedSecret(myPrivateKey: ByteArray, theirPublicKey: ByteArray): ByteArray =
        X25519.computeSharedSecret(myPrivateKey, theirPublicKey)

    fun aesKeyFromSharedSecret(sharedSecret: ByteArray, context: String = DEFAULT_CONTEXT): ByteArray =
        hkdf(sharedSecret, context)

    fun encrypt(plaintext: String, key: ByteArray, random: RandomSource = RandomSource.Secure): SealedPair {
        val nonce = random.bytes(CryptoEnvelope.NONCE_BYTES)
        val sealed = AesGcm.seal(plaintext.encodeToByteArray(), key, nonce)
        return SealedPair(Base64Text.encode(sealed), Base64Text.encode(nonce))
    }

    fun decrypt(ciphertext: String, nonce: String, key: ByteArray): String =
        AesGcm.open(Base64Text.decode(ciphertext), key, Base64Text.decode(nonce)).decodeToString(throwOnInvalidSequence = true)

    fun encryptForFriend(
        plaintext: String,
        myEncryptionPrivateKey: ByteArray,
        friendEncryptionPublicKey: ByteArray,
        context: String = DEFAULT_CONTEXT,
        random: RandomSource = RandomSource.Secure,
    ): SealedPair = encrypt(plaintext, pairKey(myEncryptionPrivateKey, friendEncryptionPublicKey, context), random)

    fun decryptFromFriend(
        ciphertext: String,
        nonce: String,
        myEncryptionPrivateKey: ByteArray,
        friendEncryptionPublicKey: ByteArray,
        context: String = DEFAULT_CONTEXT,
    ): String = decrypt(ciphertext, nonce, pairKey(myEncryptionPrivateKey, friendEncryptionPublicKey, context))

    private fun pairKey(myPrivateKey: ByteArray, theirPublicKey: ByteArray, context: String) =
        aesKeyFromSharedSecret(sharedSecret(myPrivateKey, theirPublicKey), context)
}
