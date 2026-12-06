package app.parchment.lib.identity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

// The web's lib/identity/library-crypto.ts and rotation/rebuild-records.ts (personalBlobAad).

/** Where a collection key comes from: derived from the owner's seed, or the key a share envelope carried. */
sealed interface CollectionKeySource {
    class Seed(val seed: ByteArray) : CollectionKeySource
    class Key(val key: ByteArray) : CollectionKeySource
}

data class CollectionMetadata(
    val name: String? = null,
    val description: String? = null,
    val icon: String? = null,
    val iconPack: String? = null,
    val iconColor: String? = null,
    val isPublic: Boolean? = null,
) {
    /** Absent fields are left out, as `JSON.stringify` drops `undefined`. */
    fun toJson() = JsonObject(
        buildMap {
            name?.let { put("name", JsonPrimitive(it)) }
            description?.let { put("description", JsonPrimitive(it)) }
            icon?.let { put("icon", JsonPrimitive(it)) }
            iconPack?.let { put("iconPack", JsonPrimitive(it)) }
            iconColor?.let { put("iconColor", JsonPrimitive(it)) }
            isPublic?.let { put("isPublic", JsonPrimitive(it)) }
        },
    )

    companion object {
        fun from(json: JsonObject) = CollectionMetadata(
            name = json.string("name"),
            description = json.string("description"),
            icon = json.string("icon"),
            iconPack = json.string("iconPack"),
            iconColor = json.string("iconColor"),
            isPublic = (json["isPublic"] as? JsonPrimitive)?.booleanOrNull,
        )
    }
}

/** A place in a private collection, with the web's read defaults. */
data class CollectionPoint(
    val externalIds: Map<String, String> = emptyMap(),
    val name: String = "",
    val address: String? = null,
    val lat: Double,
    val lng: Double,
    val icon: String = "map-pin",
    val iconPack: String = "lucide",
    val iconColor: String = "#F43F5E",
    val frequentType: String? = null,
) {
    fun toJson() = JsonObject(
        linkedMapOf(
            "externalIds" to JsonObject(externalIds.mapValues { JsonPrimitive(it.value) }),
            "name" to JsonPrimitive(name),
            "address" to (address?.let(::JsonPrimitive) ?: JsonNull),
            "lat" to JsonPrimitive(lat),
            "lng" to JsonPrimitive(lng),
            "icon" to JsonPrimitive(icon),
            "iconPack" to JsonPrimitive(iconPack),
            "iconColor" to JsonPrimitive(iconColor),
            "frequentType" to (frequentType?.let(::JsonPrimitive) ?: JsonNull),
        ),
    )

    companion object {
        fun from(json: JsonObject) = CollectionPoint(
            externalIds = (json["externalIds"] as? JsonObject)
                ?.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it } }?.toMap()
                .orEmpty(),
            name = json.string("name") ?: "",
            address = json.string("address"),
            lat = (json["lat"] as? JsonPrimitive)?.doubleOrNull ?: Double.NaN,
            lng = (json["lng"] as? JsonPrimitive)?.doubleOrNull ?: Double.NaN,
            icon = json.string("icon") ?: "map-pin",
            iconPack = json.string("iconPack") ?: "lucide",
            iconColor = json.string("iconColor") ?: "#F43F5E",
            frequentType = json.string("frequentType"),
        )
    }
}

/** Route, canvas and trip envelopes, each keyed per record through the collection key function. */
enum class SealedRecordKind(val keyPrefix: String, val recordType: String, val keyContext: String) {
    CanvasMetadata("canvas", "canvas-metadata", "parchment-canvas-metadata-v1"),
    CanvasBody("canvas-body", "canvas-body", "parchment-canvas-body-v1"),
    RouteMetadata("route", "route-metadata", "parchment-route-metadata-v1"),
    RouteBody("route-body", "route-body", "parchment-route-body-v1"),
    TripMetadata("trip", "trip-metadata", "parchment-trip-metadata-v1"),
    TripBody("trip-body", "trip-body", "parchment-trip-body-v1"),
    ;

    companion object {
        fun fromRecordType(recordType: String) = entries.firstOrNull { it.recordType == recordType }
    }
}

object LibraryCrypto {
    private const val COLLECTION_CONTEXT = "parchment-collection-metadata-v1"
    private val json = Json { ignoreUnknownKeys = true }

    fun personalBlobAad(userId: String, blobType: String) =
        Aad(userId, "personal-blob", blobType, KeyDerivation.PERSONAL_KEY_CONTEXT)

    fun sealPersonalBlob(value: JsonElement, seed: ByteArray, userId: String, blobType: String, random: RandomSource = RandomSource.Secure): String =
        CryptoEnvelope.sealString(JsJson.stringify(value), KeyDerivation.personalKey(seed), personalBlobAad(userId, blobType), random)

    fun openPersonalBlob(envelope: String, seed: ByteArray, userId: String, blobType: String): JsonElement =
        parse(CryptoEnvelope.openString(envelope, KeyDerivation.personalKey(seed), personalBlobAad(userId, blobType)))

    private fun collectionAad(userId: String, collectionId: String) =
        Aad(userId, "collection-metadata", collectionId, COLLECTION_CONTEXT)

    private fun collectionKey(source: CollectionKeySource, collectionId: String, version: Int) = when (source) {
        is CollectionKeySource.Key -> source.key
        is CollectionKeySource.Seed -> KeyDerivation.collectionKey(source.seed, collectionId, version)
    }

    fun sealCollectionMetadata(
        metadata: CollectionMetadata,
        source: CollectionKeySource,
        userId: String,
        collectionId: String,
        keyVersion: Int = 1,
        random: RandomSource = RandomSource.Secure,
    ): String = CryptoEnvelope.sealString(
        JsJson.stringify(metadata.toJson()),
        collectionKey(source, collectionId, keyVersion),
        collectionAad(userId, collectionId),
        random,
    )

    /** Tries the standard AAD, then the older per-collection context, then (owners only) the version 1 key. */
    fun openCollectionMetadata(
        envelope: String,
        source: CollectionKeySource,
        userId: String,
        collectionId: String,
        keyVersion: Int = 1,
    ): CollectionMetadata {
        val standard = collectionAad(userId, collectionId)
        val attempts = buildList {
            add(keyVersion to standard)
            add(keyVersion to standard.copy(keyContext = "parchment-collection-$collectionId"))
            if (source is CollectionKeySource.Seed) add(1 to standard)
        }
        var lastError: Exception? = null
        for ((version, aad) in attempts) {
            try {
                return CollectionMetadata.from(parse(CryptoEnvelope.openString(envelope, collectionKey(source, collectionId, version), aad)).jsonObject)
            } catch (e: EnvelopeException) {
                lastError = e
            }
        }
        throw lastError!!
    }

    fun collectionPointAad(collectionId: String, pointId: String, ownerUserId: String) =
        Aad(ownerUserId, "encrypted-point", pointId, "parchment-collection-$collectionId")

    fun sealCollectionPoint(
        point: CollectionPoint,
        pointId: String,
        source: CollectionKeySource,
        ownerUserId: String,
        collectionId: String,
        keyVersion: Int = 1,
        random: RandomSource = RandomSource.Secure,
    ): String = CryptoEnvelope.sealString(
        JsJson.stringify(point.toJson()),
        collectionKey(source, collectionId, keyVersion),
        collectionPointAad(collectionId, pointId, ownerUserId),
        random,
    )

    fun openCollectionPoint(
        encryptedData: String,
        pointId: String,
        source: CollectionKeySource,
        ownerUserId: String,
        collectionId: String,
        keyVersion: Int = 1,
    ): CollectionPoint = CollectionPoint.from(
        parse(
            CryptoEnvelope.openString(encryptedData, collectionKey(source, collectionId, keyVersion), collectionPointAad(collectionId, pointId, ownerUserId)),
        ).jsonObject,
    )

    private fun recordAad(kind: SealedRecordKind, userId: String, id: String) = Aad(userId, kind.recordType, id, kind.keyContext)

    private fun recordKey(kind: SealedRecordKind, seed: ByteArray, id: String) = KeyDerivation.collectionKey(seed, "${kind.keyPrefix}:$id")

    /** Unknown fields in [value] are kept, so a body read and rewritten loses nothing. */
    fun sealRecord(kind: SealedRecordKind, value: JsonElement, seed: ByteArray, userId: String, id: String, random: RandomSource = RandomSource.Secure): String =
        CryptoEnvelope.sealString(JsJson.stringify(value), recordKey(kind, seed, id), recordAad(kind, userId, id), random)

    fun openRecord(kind: SealedRecordKind, envelope: String, seed: ByteArray, userId: String, id: String): JsonElement =
        parse(CryptoEnvelope.openString(envelope, recordKey(kind, seed, id), recordAad(kind, userId, id)))

    private fun parse(text: String): JsonElement = try {
        json.parseToJsonElement(text)
    } catch (e: IllegalArgumentException) {
        throw EnvelopeException("Plaintext is not JSON", e)
    }
}

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
