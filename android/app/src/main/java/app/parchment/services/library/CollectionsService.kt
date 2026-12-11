package app.parchment.services.library

import android.util.Log
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.identity.CollectionKeySource
import app.parchment.lib.identity.CollectionMetadata
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.library.DisplayMetadata
import app.parchment.lib.library.stampMetadata
import app.parchment.types.ArchiveState
import app.parchment.types.Collection
import app.parchment.types.CollectionRole
import app.parchment.types.CollectionScheme
import app.parchment.types.DecryptedPoint
import app.parchment.types.EncryptedPoints
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a create or edit form gives: the display metadata, and for a create, the scheme. */
data class CollectionDraft(
    val name: String,
    val description: String? = null,
    val icon: String = "Bookmark",
    val iconPack: String = "lucide",
    val iconColor: String = "cobalt",
    val scheme: String = CollectionScheme.SERVER_KEY,
) {
    fun metadata() = CollectionMetadata(name = name, description = description?.takeIf { it.isNotEmpty() }, icon = icon, iconPack = iconPack, iconColor = iconColor)
}

/** A shared private collection's key at [version], opened from its share envelope. */
class SharedCollectionKey(val key: ByteArray, val version: Int)

/** Where recipients' collection keys live (`collection-keys.store.ts`); [open] reads a row's share envelope into it. */
interface SharedCollectionKeys {
    suspend fun open(collection: Collection)
    fun get(collectionId: String): SharedCollectionKey?
    fun forget(collectionId: String)
}

/**
 * The web's collections.service.ts and collection-envelope.ts: the collection endpoints and
 * 13's crypto. Each call names its account's [server]; it never touches a store.
 */
class CollectionsService(
    private val api: ApiClient,
    private val seedForReading: () -> ByteArray?,
    private val seedForWriting: () -> ByteArray,
    private val sharedKeys: SharedCollectionKeys,
) {
    /** Owned and shared collections, hydrated. Throws when the server can't be read. */
    suspend fun list(server: String, userId: String): List<Collection> {
        val owned = api.get<List<Collection>>("library/collections", server).map { it.copy(role = CollectionRole.OWNER) }
        val shared = try {
            api.get<List<Collection>>("library/collections/shared-with-me", server)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        return (owned + shared).map { hydrate(server, userId, it) }
    }

    /** Null when the server says it's gone; throws on any other failure. */
    suspend fun fetch(server: String, userId: String, id: String): Collection? = try {
        hydrate(server, userId, api.get<Collection>("library/collections/$id", server))
    } catch (e: ApiException) {
        if (e.status == 404 || e.status == 403) null else throw e
    }

    suspend fun create(server: String, userId: String, draft: CollectionDraft): Collection {
        val metadata = draft.metadata()
        if (draft.scheme == CollectionScheme.USER_E2EE) {
            val minted = api.post<Collection>("library/collections", buildJsonObject { put("scheme", CollectionScheme.USER_E2EE) }.toString(), server)
            val sealed = LibraryCrypto.sealCollectionMetadata(metadata, CollectionKeySource.Seed(seedForWriting()), minted.userId.ifEmpty { userId }, minted.id, minted.metadataKeyVersion)
            val saved = api.put<Collection>("library/collections/${minted.id}", buildJsonObject { put("metadataEncrypted", sealed) }.toString(), server)
            return hydrate(server, userId, saved.copy(role = CollectionRole.OWNER))
        }
        val body = JsonObject(metadata.toJson() + ("scheme" to JsonPrimitive(CollectionScheme.SERVER_KEY)))
        return api.post<Collection>("library/collections", body.toString(), server).copy(role = CollectionRole.OWNER)
    }

    /** A shareable collection sends plain text; a private one only its envelope, re-sealed at its key version. */
    suspend fun update(server: String, userId: String, current: Collection, draft: CollectionDraft): Collection {
        val metadata = draft.metadata()
        val body = if (current.isPrivate) {
            val sealed = LibraryCrypto.sealCollectionMetadata(metadata, writingSource(userId, current), current.userId, current.id, current.metadataKeyVersion)
            buildJsonObject { put("metadataEncrypted", sealed) }
        } else {
            metadata.toJson()
        }
        val saved = api.put<Collection>("library/collections/${current.id}", body.toString(), server)
        return hydrate(server, userId, saved.copy(role = current.role, archivedAt = current.archivedAt))
    }

    suspend fun delete(server: String, id: String) {
        api.send("DELETE", "library/collections/$id", server = server)
    }

    suspend fun setArchived(server: String, id: String, archived: Boolean): ArchiveState =
        api.decode(api.send(if (archived) "PUT" else "DELETE", "library/collections/$id/archive", server = server))

    /** The server's first collection, which it can't name in the user's language. */
    suspend fun nameStarter(server: String, collection: Collection, name: String): Collection {
        val metadata = DisplayMetadata(name = name, icon = "Bookmark", iconColor = "cobalt")
        return try {
            api.send("PUT", "library/collections/${collection.id}", buildJsonObject {
                put("name", name)
                put("icon", "Bookmark")
                put("iconColor", "cobalt")
            }.toString(), server)
            stampMetadata(collection, metadata)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't name the starter collection ${collection.id}", e)
            collection
        }
    }

    /** A private collection's places this device can open; a point that won't open is skipped. */
    suspend fun points(server: String, userId: String, collection: Collection): List<DecryptedPoint> {
        val source = keySource(userId, collection) ?: return emptyList()
        val raw = api.get<EncryptedPoints>("library/collections/${collection.id}/encrypted-points", server).points
        return raw.mapNotNull { point ->
            try {
                val opened = LibraryCrypto.openCollectionPoint(point.encryptedData, point.id, source, collection.userId, collection.id, collection.metadataKeyVersion)
                opened.toDecrypted(point.id, collection.id, point.createdAt, point.updatedAt)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't open point ${point.id} in ${collection.id}")
                null
            }
        }
    }

    /** Seals [point] under a client-minted id, as the AAD binds it, and saves it. */
    suspend fun createPoint(server: String, userId: String, collection: Collection, pointId: String, point: CollectionPoint): DecryptedPoint {
        val sealed = LibraryCrypto.sealCollectionPoint(point, pointId, writingSource(userId, collection), collection.userId, collection.id, collection.metadataKeyVersion)
        api.send("POST", "library/collections/${collection.id}/encrypted-points", buildJsonObject {
            put("id", pointId)
            put("encryptedData", sealed)
            put("nonce", "")
        }.toString(), server)
        return point.toDecrypted(pointId, collection.id, null, null)
    }

    suspend fun deletePoint(server: String, collectionId: String, pointId: String) {
        api.send("DELETE", "library/collections/$collectionId/encrypted-points/$pointId", server = server)
    }

    /**
     * Fills in the display metadata (`hydrateDecryptedMetadata`). A private collection this device can't
     * open is locked; a shareable one with an envelope that won't open just has no name. A legacy
     * envelope on a shareable collection the user owns is moved to plain text.
     */
    suspend fun hydrate(server: String, userId: String, collection: Collection): Collection {
        if (collection.userId != userId) sharedKeys.open(collection)
        val source = keySource(userId, collection)
        val envelope = collection.metadataEncrypted
        if (envelope == null) return collection.copy(locked = collection.isPrivate && source == null)
        val opened = try {
            source ?: return collection.copy(locked = collection.isPrivate)
            LibraryCrypto.openCollectionMetadata(envelope, source, collection.userId, collection.id, collection.metadataKeyVersion)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return collection.copy(locked = collection.isPrivate)
        }
        val hydrated = stampMetadata(collection.copy(locked = false), DisplayMetadata(opened.name, opened.description, opened.icon, opened.iconPack, opened.iconColor))
        if (!collection.isPrivate && collection.userId == userId) return moveToCleartext(server, hydrated)
        return hydrated
    }

    private suspend fun moveToCleartext(server: String, collection: Collection): Collection = try {
        val body = CollectionMetadata(collection.name ?: "", collection.description, collection.icon, collection.iconPack, collection.iconColor).toJson()
        api.send("PUT", "library/collections/${collection.id}", body.toString(), server)
        collection.copy(metadataEncrypted = null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't move ${collection.id}'s metadata to plain text", e)
        collection
    }

    /** Owners derive from the seed; a recipient uses the key its envelope carried, only at the row's current version. */
    fun keySource(userId: String, collection: Collection): CollectionKeySource? {
        if (collection.userId == userId) return seedForReading()?.let(CollectionKeySource::Seed)
        return sharedKeys.get(collection.id)?.takeIf { it.version == collection.metadataKeyVersion }?.let { CollectionKeySource.Key(it.key) }
    }

    /** The current key itself (`collectionKey`), for sealing into a friend's envelope. */
    fun collectionKey(userId: String, collection: Collection): ByteArray? = when (val source = keySource(userId, collection)) {
        is CollectionKeySource.Key -> source.key
        is CollectionKeySource.Seed -> KeyDerivation.collectionKey(source.seed, collection.id, collection.metadataKeyVersion)
        null -> null
    }

    /** Owners seal with the seed, refused while out of sync; an editor with the shared key. */
    private fun writingSource(userId: String, collection: Collection): CollectionKeySource =
        if (collection.userId == userId) CollectionKeySource.Seed(seedForWriting())
        else keySource(userId, collection) ?: throw IllegalStateException("No key to this collection on this device")

    private companion object {
        const val TAG = "CollectionsService"
    }
}

/** True for the server's unnamed first collection (`isUnnamedStarter`). */
fun isUnnamedStarter(collection: Collection): Boolean =
    collection.role == CollectionRole.OWNER && !collection.isPrivate && collection.metadataEncrypted == null && collection.name == null

private fun CollectionPoint.toDecrypted(id: String, collectionId: String, createdAt: String?, updatedAt: String?) = DecryptedPoint(
    id = id,
    collectionId = collectionId,
    externalIds = externalIds,
    name = name,
    address = address,
    lat = lat,
    lng = lng,
    icon = icon,
    iconPack = iconPack,
    iconColor = iconColor,
    frequentType = frequentType,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
