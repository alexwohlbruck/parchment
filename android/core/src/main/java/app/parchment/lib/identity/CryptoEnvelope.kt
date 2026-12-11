package app.parchment.lib.identity

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// The web's lib/identity/crypto-envelope.ts: the v2 envelope and its AAD.

/** Where every nonce and key comes from, so tests can replay the vectors' bytes. */
fun interface RandomSource {
    fun bytes(size: Int): ByteArray

    companion object {
        val Secure = RandomSource { size -> ByteArray(size).also(SecureRandom()::nextBytes) }
    }
}

class EnvelopeException(message: String, cause: Throwable? = null) : GeneralSecurityException(message, cause)

/** The four fields AES-GCM authenticates alongside every v2 envelope. */
data class Aad(val userId: String, val recordType: String, val recordId: String, val keyContext: String) {
    /** Each field as its UTF-8 length in two big-endian bytes, then its bytes. */
    fun encode(): ByteArray {
        val parts = listOf(userId, recordType, recordId, keyContext).map { it.encodeToByteArray() }
        if (parts.any { it.size > 0xFFFF }) throw EnvelopeException("AAD field exceeds 65535 bytes")
        val out = ByteArray(parts.sumOf { 2 + it.size })
        var offset = 0
        for (part in parts) {
            out[offset++] = (part.size shr 8).toByte()
            out[offset++] = part.size.toByte()
            part.copyInto(out, offset)
            offset += part.size
        }
        return out
    }
}

object CryptoEnvelope {
    const val VERSION_V2: Byte = 0x02
    const val ALGO_AES_256_GCM: Byte = 0x01
    const val NONCE_BYTES = 12
    private const val HEADER_BYTES = 2
    private const val TAG_BITS = 128
    private const val MIN_BYTES = HEADER_BYTES + NONCE_BYTES + TAG_BITS / 8

    /** `[0x02][0x01][nonce][ciphertext][tag]` under [key], with a fresh nonce from [random]. */
    fun seal(plaintext: ByteArray, key: ByteArray, aad: Aad, random: RandomSource = RandomSource.Secure): ByteArray {
        requireKey(key)
        val nonce = random.bytes(NONCE_BYTES)
        val sealed = AesGcm.seal(plaintext, key, nonce, aad.encode())
        return byteArrayOf(VERSION_V2, ALGO_AES_256_GCM) + nonce + sealed
    }

    /** Throws on a short envelope, another version or algorithm, the wrong key or AAD, or tampering. */
    fun open(envelope: ByteArray, key: ByteArray, aad: Aad): ByteArray {
        requireKey(key)
        if (envelope.size < MIN_BYTES) throw EnvelopeException("Envelope too short: ${envelope.size} bytes")
        if (envelope[0] != VERSION_V2) throw EnvelopeException("Unsupported envelope version ${envelope[0]}")
        if (envelope[1] != ALGO_AES_256_GCM) throw EnvelopeException("Unsupported algorithm ${envelope[1]}")
        val nonce = envelope.copyOfRange(HEADER_BYTES, HEADER_BYTES + NONCE_BYTES)
        return AesGcm.open(envelope.copyOfRange(HEADER_BYTES + NONCE_BYTES, envelope.size), key, nonce, aad.encode())
    }

    fun sealString(plaintext: String, key: ByteArray, aad: Aad, random: RandomSource = RandomSource.Secure): String =
        Base64Text.encode(seal(plaintext.encodeToByteArray(), key, aad, random))

    fun openString(envelope: String, key: ByteArray, aad: Aad): String =
        open(Base64Text.decode(envelope), key, aad).decodeToString(throwOnInvalidSequence = true)

    private fun requireKey(key: ByteArray) {
        if (key.size != 32) throw EnvelopeException("AES-256-GCM key must be 32 bytes, got ${key.size}")
    }
}

/** AES-256-GCM through JCA; the output is ciphertext followed by the 16-byte tag. */
object AesGcm {
    private const val TAG_BITS = 128

    fun seal(plaintext: ByteArray, key: ByteArray, nonce: ByteArray, aad: ByteArray? = null): ByteArray =
        cipher(Cipher.ENCRYPT_MODE, key, nonce, aad).doFinal(plaintext)

    fun open(sealed: ByteArray, key: ByteArray, nonce: ByteArray, aad: ByteArray? = null): ByteArray = try {
        cipher(Cipher.DECRYPT_MODE, key, nonce, aad).doFinal(sealed)
    } catch (e: GeneralSecurityException) {
        throw EnvelopeException("Decryption failed", e)
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray?) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            aad?.let(::updateAAD)
        }
}

/** RFC 4648 base64, padded; reads either alphabet with or without padding, as `base64urlToBytes` does. */
object Base64Text {
    fun encode(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)

    fun decode(text: String): ByteArray =
        java.util.Base64.getDecoder().decode(text.trim().replace('-', '+').replace('_', '/').let { it + "=".repeat((4 - it.length % 4) % 4) })

    fun encodeUrl(bytes: ByteArray): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
