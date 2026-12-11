package app.parchment.lib.identity

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The web's known-answer vectors (web/src/lib/identity/vectors.test.ts), from the copied vectors.json. */
class VectorsTest {
    private val vectors = Json.parseToJsonElement(
        checkNotNull(javaClass.classLoader?.getResource("identity/vectors.json")).readText(),
    ).jsonObject.getValue("vectors").jsonArray.map { it.jsonObject }

    /** Kinds whose envelopes hold JSON: opening must match, byte-identical output is only expected. */
    private val jsonEnvelopeKinds = setOf(
        "personal-blob", "collection-metadata", "collection-metadata-legacy-context", "collection-point", "sealed-record", "collection-share", "device-record",
    )

    @Test
    fun everyVector() {
        val failures = mutableListOf<String>()
        for (vector in vectors) {
            val kind = vector.str("kind")
            val name = vector.str("name")
            val input = vector.getValue("input").jsonObject
            val expected = vector.getValue("expected").jsonObject
            try {
                check(kind, input, expected, name)
            } catch (e: AssertionError) {
                failures += "$name: ${e.message}"
            } catch (e: Exception) {
                failures += "$name: ${e::class.simpleName} ${e.message}"
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun everyKindIsCovered() {
        val handled = setOf(
            "base64", "hkdf", "x25519", "ed25519", "aes-256-gcm", "recovery-words", "seed-keys", "collection-key", "aad-encoding",
            "envelope-v2", "legacy-v1-blob", "metadata-field", "static-dh", "prf-salt", "passkey-slot", "device-transfer",
            "safety-number", "compare-bytes", "canonical-json", "signable-v1", "signable-v2", "relationship-id", "friend-share-v2",
        ) + jsonEnvelopeKinds
        assertEquals(emptySet<String>(), vectors.map { it.str("kind") }.toSet() - handled)
    }

    private fun check(kind: String, input: JsonObject, expected: JsonObject, name: String) {
        val random = input["random"]?.jsonArray?.map { it.jsonPrimitive.content.unhex() }.orEmpty().let(::queue)
        if (kind in jsonEnvelopeKinds) return checkJsonEnvelope(kind, input, expected, random, name)
        val actual = actual(kind, input, random)
        assertTrue("expected ${JsJson.stringify(expected)}\nactual   ${JsJson.stringify(actual)}", sameJson(expected, actual))
    }

    private fun actual(kind: String, i: JsonObject, random: RandomSource): JsonObject = when (kind) {
        "base64" -> {
            val base64 = Base64Text.encode(i.hex("bytes"))
            obj("base64" to base64, "decoded" to Base64Text.decode(base64).hex())
        }
        "hkdf" -> obj("okm" to hkdf(i.hex("ikm"), i.hex("info"), i.getValue("length").jsonPrimitive.int, i.hex("salt").takeIf { it.isNotEmpty() }).hex())
        "x25519" -> obj(
            "publicKey" to KeyDerivation.x25519PublicKey(i.hex("privateKey")).hex(),
            "sharedSecret" to FriendEncryption.sharedSecret(i.hex("privateKey"), i.hex("peerPublicKey")).hex(),
        )
        "ed25519" -> {
            val publicKey = KeyDerivation.ed25519PublicKey(i.hex("privateKey"))
            val signature = Signing.sign(i.str("message"), i.hex("privateKey"))
            obj("publicKey" to publicKey.hex(), "signature" to Base64Text.decode(signature).hex(), "verified" to Signing.verify(i.str("message"), signature, publicKey))
        }
        "aes-256-gcm" -> obj(
            "plaintext" to FriendEncryption.decrypt(Base64Text.encode(i.hex("ciphertextAndTag")), Base64Text.encode(i.hex("nonce")), i.hex("key")).encodeToByteArray().hex(),
        )
        "recovery-words" -> {
            val words = recoveryWords.fromSeed(i.hex("seed")).joinToString(" ")
            obj("words" to words, "seed" to recoveryWords.parse(words).hex())
        }
        "seed-keys" -> {
            val seed = i.hex("seed")
            val keys = KeyDerivation.allKeys(seed)
            obj(
                "signingPrivateKey" to keys.signing.privateKey.hex(),
                "signingPublicKey" to Base64Text.encode(keys.signing.publicKey),
                "encryptionPrivateKey" to keys.encryption.privateKey.hex(),
                "encryptionPublicKey" to Base64Text.encode(keys.encryption.publicKey),
                "personalKey" to KeyDerivation.personalKey(seed).hex(),
                "metadataKey" to KeyDerivation.metadataKey(seed).hex(),
            )
        }
        "collection-key" -> obj("key" to KeyDerivation.collectionKey(i.hex("seed"), i.str("collectionId"), i.int("keyVersion")).hex())
        "aad-encoding" -> obj("bytes" to i.aad("aad").encode().hex())
        "envelope-v2" -> {
            val envelope = CryptoEnvelope.sealString(i.str("plaintext"), i.hex("key"), i.aad("aad"), random)
            obj("envelope" to envelope, "opened" to CryptoEnvelope.openString(envelope, i.hex("key"), i.aad("aad")))
        }
        "legacy-v1-blob" -> {
            val blob = FriendEncryption.encrypt(i.str("plaintext"), i.hex("key"), random)
            obj("ciphertext" to blob.ciphertext, "nonce" to blob.nonce, "opened" to FriendEncryption.decrypt(blob.ciphertext, blob.nonce, i.hex("key")))
        }
        "metadata-field" -> {
            val envelope = MetadataCrypto.seal(i.str("plaintext"), i.hex("seed"), i.str("userId"), i.str("fieldName"), random)
            obj("envelope" to envelope, "opened" to MetadataCrypto.open(envelope, i.hex("seed"), i.str("userId"), i.str("fieldName")))
        }
        "static-dh" -> {
            val sender = KeyDerivation.allKeys(i.hex("senderSeed")).encryption
            val recipient = KeyDerivation.allKeys(i.hex("recipientSeed")).encryption
            val context = i.str("context")
            val sealed = FriendEncryption.encryptForFriend(i.str("plaintext"), sender.privateKey, recipient.publicKey, context, random)
            obj(
                "aesKey" to FriendEncryption.aesKeyFromSharedSecret(FriendEncryption.sharedSecret(sender.privateKey, recipient.publicKey), context).hex(),
                "ciphertext" to sealed.ciphertext,
                "nonce" to sealed.nonce,
                "opened" to FriendEncryption.decryptFromFriend(sealed.ciphertext, sealed.nonce, recipient.privateKey, sender.publicKey, context),
            )
        }
        "prf-salt" -> obj("salt" to PasskeyPrf.prfSalt.hex())
        "passkey-slot" -> {
            val seed = i.hex("seed")
            val identity = KeyDerivation.signingKeyPair(seed)
            val prf = i.hex("prfOutput")
            val slot = PasskeyPrf.buildSlot(seed, prf, i.str("userId"), i.str("credentialId"), identity.privateKey, random)
            obj(
                "wrapKey" to PasskeyPrf.wrapKey(prf).hex(),
                "slot" to obj("credentialId" to slot.credentialId, "wrappedKm" to slot.wrappedKm, "wrapAlgo" to slot.wrapAlgo, "slotSignature" to slot.slotSignature),
                "verified" to PasskeyPrf.verifySlot(slot, i.str("userId"), identity.publicKey),
                "unwrappedSeed" to PasskeyPrf.unwrapSlot(slot, prf, i.str("userId")).hex(),
            )
        }
        "device-transfer" -> {
            val seed = i.hex("seed")
            val identity = KeyDerivation.signingKeyPair(seed)
            val senderPrivate = i.hex("senderEphemeralPrivateKey")
            val receiverPrivate = i.hex("receiverEphemeralPrivateKey")
            val senderPublic = KeyDerivation.x25519PublicKey(senderPrivate)
            val receiverPublic = KeyDerivation.x25519PublicKey(receiverPrivate)
            val session = i.str("sessionId")
            val payload = DeviceTransfer.sealSeed(seed, senderPrivate, senderPublic, receiverPublic, session, identity.privateKey, random)
            obj(
                "receiverEphemeralPublicKey" to Base64Text.encode(receiverPublic),
                "sas" to DeviceTransfer.deriveSas(receiverPublic, senderPublic, session),
                "sasSwapped" to DeviceTransfer.deriveSas(senderPublic, receiverPublic, session),
                "payload" to obj("senderEphemeralPub" to payload.senderEphemeralPub, "sealedSeed" to payload.sealedSeed, "senderSignature" to payload.senderSignature),
                "openedSeed" to DeviceTransfer.openSeed(payload, receiverPrivate, receiverPublic, session, identity.publicKey).hex(),
            )
        }
        "safety-number" -> {
            val a = Base64Text.encode(KeyDerivation.signingKeyPair(i.hex("seedA")).publicKey)
            val b = Base64Text.encode(KeyDerivation.signingKeyPair(i.hex("seedB")).publicKey)
            obj("number" to KeyPinning.deriveSafetyNumber(a, b), "swapped" to KeyPinning.deriveSafetyNumber(b, a))
        }
        "compare-bytes" -> obj("sign" to Integer.signum(Signing.compareBytes(i.hex("a"), i.hex("b"))))
        "canonical-json" -> try {
            obj("json" to CanonicalJson.canonicalJson(i.getValue("value")))
        } catch (_: NonCanonicalJsonException) {
            obj("error" to "NonCanonicalJsonError")
        }
        "signable-v1", "signable-v2" -> {
            val keys = KeyDerivation.signingKeyPair(i.hex("seed"))
            val message = if (kind == "signable-v1") Signing.buildSignableMessage(i.str("type"), i.getValue("payload").jsonObject)
            else CanonicalJson.buildClientSignableV2(i.getValue("envelope").jsonObject)
            val signature = Signing.sign(message, keys.privateKey)
            obj("message" to message, "signature" to signature, "verified" to Signing.verify(message, signature, keys.publicKey))
        }
        "relationship-id" -> obj("id" to FriendShare.relationshipId(i.str("a"), i.str("b")), "swapped" to FriendShare.relationshipId(i.str("b"), i.str("a")))
        "friend-share-v2" -> {
            val sender = KeyDerivation.allKeys(i.hex("senderSeed"))
            val recipient = KeyDerivation.allKeys(i.hex("recipientSeed"))
            val b = i.getValue("binding").jsonObject
            val binding = FriendShareBinding(b.str("senderId"), b.str("recipientId"), b.str("relationshipId"), b.str("timestamp"))
            val blob = FriendShare.encrypt(i.str("plaintext"), sender.signing.privateKey, recipient.encryption.publicKey, binding, random)
            obj("blob" to blob, "opened" to FriendShare.decrypt(blob, recipient.encryption.privateKey, sender.signing.publicKey, binding))
        }
        else -> error("no runner for $kind")
    }

    /** Opens the web's envelope to `opened`, and our own envelope with the same nonce to the same value. */
    private fun checkJsonEnvelope(kind: String, i: JsonObject, expected: JsonObject, random: RandomSource, name: String) {
        val opened = expected.getValue("opened")
        val (envelopeField, seal, open) = envelopeCodec(kind, i)
        val web = expected.getValue(envelopeField).jsonPrimitive.content
        val webNonce = expected["nonce"]?.jsonPrimitive?.content
        assertTrue("web envelope opens to ${JsJson.stringify(open(web, webNonce))}", sameJson(opened, open(web, webNonce)))
        val (ours, ourNonce) = seal(random)
        assertTrue("own envelope opens", sameJson(opened, open(ours, ourNonce)))
        if (ours != web) println("WARN $name: envelope bytes differ from the web's")
    }

    private data class Codec(val field: String, val seal: (RandomSource) -> Pair<String, String?>, val open: (String, String?) -> JsonElement)

    private fun envelopeCodec(kind: String, i: JsonObject): Codec = when (kind) {
        "personal-blob" -> Codec(
            "envelope",
            { r -> LibraryCrypto.sealPersonalBlob(i.getValue("value"), i.hex("seed"), i.str("userId"), i.str("blobType"), r) to null },
            { e, _ -> LibraryCrypto.openPersonalBlob(e, i.hex("seed"), i.str("userId"), i.str("blobType")) },
        )
        "collection-metadata", "collection-metadata-legacy-context" -> {
            val source = if ("key" in i) CollectionKeySource.Key(i.hex("key")) else CollectionKeySource.Seed(i.hex("seed"))
            val metadata = CollectionMetadata.from(i.getValue("metadata").jsonObject)
            val version = i.int("keyVersion")
            Codec(
                "envelope",
                { r ->
                    if (kind == "collection-metadata") LibraryCrypto.sealCollectionMetadata(metadata, source, i.str("userId"), i.str("collectionId"), version, r) to null
                    else CryptoEnvelope.sealString(
                        JsJson.stringify(metadata.toJson()),
                        KeyDerivation.collectionKey(i.hex("seed"), i.str("collectionId"), version),
                        i.aad("legacyAad"),
                        r,
                    ) to null
                },
                { e, _ -> LibraryCrypto.openCollectionMetadata(e, source, i.str("userId"), i.str("collectionId"), version).toJson() },
            )
        }
        "collection-point" -> {
            val source = CollectionKeySource.Seed(i.hex("seed"))
            val pointId = i.str("pointId")
            val args = Triple(i.str("ownerUserId"), i.str("collectionId"), i.int("keyVersion"))
            Codec(
                "encryptedData",
                { r -> LibraryCrypto.sealCollectionPoint(CollectionPoint.from(i.getValue("point").jsonObject), pointId, source, args.first, args.second, args.third, r) to null },
                { e, _ ->
                    val point = LibraryCrypto.openCollectionPoint(e, pointId, source, args.first, args.second, args.third)
                    JsonObject(mapOf("id" to JsonPrimitive(pointId)) + point.toJson())
                },
            )
        }
        "device-record" -> {
            val seed = i.hex("seed")
            val userId = i.str("userId")
            val deviceId = i.str("deviceId")
            val value = i.getValue("value").jsonObject
            if (i.str("record") == "device-info") {
                val info = DeviceEncryption.Info(value.getValue("name").jsonPrimitive.content, value.getValue("model").jsonPrimitive.content)
                Codec(
                    "envelope",
                    { r -> DeviceEncryption.sealInfo(info, seed, userId, deviceId, r) to null },
                    { e, _ -> Json.parseToJsonElement(DeviceEncryption.openInfo(e, seed, userId, deviceId).toJsonText()) },
                )
            } else {
                val location = checkNotNull(app.parchment.lib.friends.LocationData.parse(JsJson.stringify(value)))
                val nonce = i.str("nonce")
                Codec(
                    "envelope",
                    { r -> DeviceEncryption.sealLocation(location, seed, userId, deviceId, nonce, r) to null },
                    { e, _ -> Json.parseToJsonElement(checkNotNull(DeviceEncryption.openLocation(e, seed, userId, deviceId, nonce)).toJsonText()) },
                )
            }
        }
        "sealed-record" -> {
            val record = checkNotNull(SealedRecordKind.fromRecordType(i.str("record")))
            Codec(
                "envelope",
                { r -> LibraryCrypto.sealRecord(record, i.getValue("value"), i.hex("seed"), i.str("userId"), i.str("id"), r) to null },
                { e, _ -> LibraryCrypto.openRecord(record, e, i.hex("seed"), i.str("userId"), i.str("id")) },
            )
        }
        "collection-share" -> {
            val owner = KeyDerivation.allKeys(i.hex("ownerSeed")).encryption
            val recipient = KeyDerivation.allKeys(i.hex("recipientSeed")).encryption
            val collectionId = i.str("collectionId")
            val scheme = i.str("scheme")
            val grant = if (scheme == "user-e2ee") {
                CollectionShareGrant(collectionId, scheme, KeyDerivation.collectionKey(i.hex("ownerSeed"), collectionId, i.int("keyVersion")), i.int("keyVersion"))
            } else CollectionShareGrant(collectionId, scheme)
            Codec(
                "encryptedData",
                { r -> CollectionShare.seal(grant, owner.privateKey, recipient.publicKey, r).let { it.ciphertext to it.nonce } },
                { e, nonce ->
                    val opened = CollectionShare.open(SealedPair(e, checkNotNull(nonce)), recipient.privateKey, owner.publicKey)
                    JsonObject(
                        buildMap {
                            put("collectionId", JsonPrimitive(opened.collectionId))
                            put("scheme", JsonPrimitive(opened.scheme))
                            opened.key?.let { put("key", JsonPrimitive(it.hex())) }
                            opened.keyVersion?.let { put("keyVersion", JsonPrimitive(it)) }
                        },
                    )
                },
            )
        }
        else -> error("no codec for $kind")
    }

    companion object {
        val recoveryWords by lazy { RecoveryWords(File("src/main/assets/bip39-english.txt").readLines().filter { it.isNotBlank() }) }

        fun queue(values: List<ByteArray>): RandomSource {
            val pending = ArrayDeque(values)
            return RandomSource { size ->
                val next = pending.removeFirstOrNull() ?: error("vector supplies no $size-byte random value here")
                check(next.size == size) { "vector supplies ${next.size} bytes where $size were asked for" }
                next
            }
        }

        fun String.unhex(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

        private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
        private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
        private fun JsonObject.hex(key: String) = str(key).unhex()
        private fun JsonObject.aad(key: String) = getValue(key).jsonObject.let { Aad(it.str("userId"), it.str("recordType"), it.str("recordId"), it.str("keyContext")) }

        private fun obj(vararg pairs: Pair<String, Any>) = JsonObject(
            pairs.associate { (key, value) ->
                key to when (value) {
                    is JsonElement -> value
                    is String -> JsonPrimitive(value)
                    is Number -> JsonPrimitive(value)
                    is Boolean -> JsonPrimitive(value)
                    else -> error("unsupported $value")
                }
            },
        )

        /** JSON value equality, comparing numbers by value as `toEqual` does. */
        fun sameJson(a: JsonElement, b: JsonElement): Boolean = when {
            a is JsonObject && b is JsonObject -> a.keys == b.keys && a.all { (k, v) -> sameJson(v, b.getValue(k)) }
            a is JsonArray && b is JsonArray -> a.size == b.size && a.indices.all { sameJson(a[it], b[it]) }
            a is JsonNull || b is JsonNull -> a is JsonNull && b is JsonNull
            a is JsonPrimitive && b is JsonPrimitive -> when {
                a.isString || b.isString -> a.isString == b.isString && a.content == b.content
                else -> a.content == b.content || (a.content.toDoubleOrNull() ?: Double.NaN) == b.content.toDoubleOrNull()
            }
            else -> false
        }
    }
}
