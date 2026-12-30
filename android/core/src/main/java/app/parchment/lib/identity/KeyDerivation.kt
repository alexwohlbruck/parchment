package app.parchment.lib.identity

import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519

// The web's lib/identity/key-derivation.ts.

class KeyPair(val publicKey: ByteArray, val privateKey: ByteArray)

class DerivedKeys(val signing: KeyPair, val encryption: KeyPair)

/** HKDF-SHA256; a null or empty salt is 32 zero bytes, as every Parchment key uses. */
fun hkdf(ikm: ByteArray, info: String, length: Int = 32, salt: ByteArray? = null): ByteArray =
    hkdf(ikm, info.encodeToByteArray(), length, salt)

fun hkdf(ikm: ByteArray, info: ByteArray, length: Int, salt: ByteArray? = null): ByteArray =
    Hkdf.computeHkdf("HMACSHA256", ikm, salt, info, length)

object KeyDerivation {
    const val SEED_BYTES = 32
    const val PERSONAL_KEY_CONTEXT = "parchment-personal-v1"
    const val METADATA_KEY_CONTEXT = "parchment-metadata-v1"

    fun generateSeed(random: RandomSource = RandomSource.Secure): ByteArray = random.bytes(SEED_BYTES)

    /** The HKDF output is the Ed25519 seed itself (RFC 8032); it is never hashed again here. */
    fun signingKeyPair(seed: ByteArray): KeyPair {
        val private = hkdf(seed, "parchment-signing-v1")
        return KeyPair(ed25519PublicKey(private), private)
    }

    fun encryptionKeyPair(seed: ByteArray): KeyPair {
        val private = hkdf(seed, "parchment-encryption-v1")
        return KeyPair(X25519.publicFromPrivate(private), private)
    }

    fun allKeys(seed: ByteArray) = DerivedKeys(signingKeyPair(seed), encryptionKeyPair(seed))

    fun personalKey(seed: ByteArray): ByteArray = hkdf(seed, PERSONAL_KEY_CONTEXT)

    fun metadataKey(seed: ByteArray): ByteArray = hkdf(seed, METADATA_KEY_CONTEXT)

    fun collectionKey(seed: ByteArray, collectionId: String, keyVersion: Int = 1): ByteArray =
        hkdf(seed, if (keyVersion == 1) "parchment-collection-$collectionId" else "parchment-collection-$collectionId-v$keyVersion")

    fun ed25519PublicKey(privateSeed: ByteArray): ByteArray = Ed25519Sign.KeyPair.newKeyPairFromSeed(privateSeed).publicKey

    fun x25519PublicKey(privateKey: ByteArray): ByteArray = X25519.publicFromPrivate(privateKey)
}
