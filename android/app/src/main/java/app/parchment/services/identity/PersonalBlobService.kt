package app.parchment.services.identity

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.types.PersonalBlobEnvelope
import java.net.URLEncoder
import java.security.GeneralSecurityException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** This device's seed is older than the account's keys, so writing would strand data. */
class StaleKeysException : Exception()

/** The stored blob exists but won't open with this seed; never mistake it for empty. */
class BlobUnreadableException(val blobType: String) : Exception()

/**
 * The web's personal-blob.service.ts: one JSON document per type, sealed under the personal key and
 * stored at `/users/me/blobs/:type`. 13d is its first user.
 */
class PersonalBlobService(private val api: ApiClient, private val identity: IdentityService) {
    private var kmVersion: Int? = null

    /** After the seed or the account changes. */
    fun resetKeyVersion() {
        kmVersion = null
    }

    /** Null when there's none (204 or 404). */
    suspend fun load(server: String, userId: String, seed: ByteArray, blobType: String): JsonElement? {
        val body = try {
            api.request("GET", path(blobType), server = server)
        } catch (e: ApiException) {
            if (e.status == 404) return null
            throw e
        }
        if (body.status == 204 || body.body.isBlank()) return null
        return try {
            val envelope = json.decodeFromString(PersonalBlobEnvelope.serializer(), body.body)
            LibraryCrypto.openPersonalBlob(envelope.encryptedBlob, seed, userId, blobType)
        } catch (_: GeneralSecurityException) {
            throw BlobUnreadableException(blobType)
        } catch (_: SerializationException) {
            throw BlobUnreadableException(blobType)
        } catch (_: IllegalArgumentException) {
            throw BlobUnreadableException(blobType)
        }
    }

    suspend fun save(server: String, userId: String, seed: ByteArray, blobType: String, value: JsonElement) {
        val envelope = LibraryCrypto.sealPersonalBlob(value, seed, userId, blobType)
        val version = kmVersionFor(server, seed)
        try {
            api.send(
                "PUT",
                path(blobType),
                buildJsonObject {
                    put("encryptedBlob", envelope)
                    put("nonce", "")
                    put("kmVersion", version)
                }.toString(),
                server,
            )
        } catch (e: ApiException) {
            if (e.status != 409) throw e
            resetKeyVersion()
            throw StaleKeysException()
        }
    }

    suspend fun delete(server: String, blobType: String) {
        try {
            api.send("DELETE", path(blobType), server = server)
        } catch (e: ApiException) {
            if (e.status != 404) throw e
        }
    }

    /** The account's key version, once per launch, after checking the server's keys are this seed's. */
    private suspend fun kmVersionFor(server: String, seed: ByteArray): Int {
        kmVersion?.let { return it }
        val current = identity.identity(server)
        val own = Base64Text.encode(KeyDerivation.signingKeyPair(seed).publicKey)
        if (current.signingKey != own) throw StaleKeysException()
        return current.kmVersion.also { kmVersion = it }
    }

    private fun path(blobType: String) = "users/me/blobs/${URLEncoder.encode(blobType, Charsets.UTF_8.name())}"

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
