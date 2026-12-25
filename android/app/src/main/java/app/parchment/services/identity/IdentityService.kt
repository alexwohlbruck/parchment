package app.parchment.services.identity

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.DerivedKeys
import app.parchment.lib.identity.WrappedKmSlot
import app.parchment.types.AliasAvailability
import app.parchment.types.AliasUpdate
import app.parchment.types.Identity
import app.parchment.types.WrapSecret
import app.parchment.types.WrappedKeySlot
import app.parchment.types.WrappedKeySlots
import java.net.URLEncoder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The account already has different keys, so setup must restore them instead. */
class KeysAlreadyRegisteredException : Exception()

/** The identity endpoints, each for an account's [server]. The web's identity.service.ts and passkey-slot.service.ts calls. */
class IdentityService(private val api: ApiClient) {
    /** Throws when the server can't be asked, so a failure never reads as "no identity". */
    suspend fun identity(server: String): Identity = api.get("users/me/identity", server)

    suspend fun registerKeys(server: String, keys: DerivedKeys) {
        try {
            api.send(
                "PUT",
                "users/me/keys",
                buildJsonObject {
                    put("signingKey", Base64Text.encode(keys.signing.publicKey))
                    put("encryptionKey", Base64Text.encode(keys.encryption.publicKey))
                }.toString(),
                server,
            )
        } catch (e: ApiException) {
            if (e.status == 409) throw KeysAlreadyRegisteredException()
            throw e
        }
    }

    suspend fun updateAlias(server: String, alias: String): AliasUpdate =
        api.patch("users/me/alias", buildJsonObject { put("alias", alias) }.toString(), server)

    suspend fun isAliasAvailable(server: String, alias: String): Boolean =
        api.get<AliasAvailability>("users/alias/check?alias=${URLEncoder.encode(alias, Charsets.UTF_8.name())}", server).available

    /** Made on first request; the same for this device until "Sign out other devices" rotates it. */
    suspend fun wrapSecret(server: String, deviceId: String): ByteArray =
        Base64Text.decode(api.get<WrapSecret>("users/me/devices/$deviceId/wrap-secret", server).secret)

    suspend fun slots(server: String): List<WrappedKeySlot> = try {
        api.get<WrappedKeySlots>("users/me/wrapped-keys", server).slots
    } catch (e: ApiException) {
        if (e.status == 404) emptyList() else throw e
    }

    suspend fun uploadSlot(server: String, slot: WrappedKmSlot) {
        api.send(
            "POST",
            "users/me/wrapped-keys",
            buildJsonObject {
                put("credentialId", slot.credentialId)
                put("wrappedKm", slot.wrappedKm)
                put("wrapAlgo", slot.wrapAlgo)
                put("slotSignature", slot.slotSignature)
            }.toString(),
            server,
        )
    }

    suspend fun markSlotUsed(server: String, credentialId: String) {
        api.send("POST", "users/me/wrapped-keys/${URLEncoder.encode(credentialId, Charsets.UTF_8.name())}/used", server = server)
    }
}
