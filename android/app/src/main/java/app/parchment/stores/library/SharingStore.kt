package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.api.ApiException
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.CollectionShare
import app.parchment.lib.identity.CollectionShareGrant
import app.parchment.lib.identity.Federation
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.ShareRecipient
import app.parchment.lib.identity.friendDisplayName
import app.parchment.lib.library.CollectionRekey
import app.parchment.lib.library.PublicLinkKind
import app.parchment.lib.library.RekeyInputs
import app.parchment.lib.library.publicLinkUrl
import app.parchment.services.library.NewShare
import app.parchment.services.library.SharedCollectionKeys
import app.parchment.services.library.SharingService
import app.parchment.services.storage.AccountScope
import app.parchment.services.storage.AccountSession
import app.parchment.stores.friends.FriendKeyPinsStore
import app.parchment.stores.friends.FriendsStore
import app.parchment.stores.identity.IdentityStore
import app.parchment.types.Collection
import app.parchment.types.CollectionRole
import app.parchment.types.CollectionScheme
import app.parchment.types.Friendship
import app.parchment.types.OutgoingShare
import app.parchment.types.ShareResource
import app.parchment.types.ShareStatus
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Each failure the share sheet names, mapped to its `sharing.errors.*` message. */
enum class ShareProblem(val key: String) {
    IdentityRequired("sharing.errors.identityRequired"),
    MissingFriendKey("sharing.errors.missingFriendKey"),
    FriendKeysChanged("sharing.errors.friendKeysChanged"),
    NotFriends("sharing.errors.notFriends"),
    CreateFailed("sharing.errors.createFailed"),
    RoleChangeFailed("sharing.errors.roleChangeFailed"),
    RevokeFailed("sharing.errors.revokeFailed"),
    RemainingKeysMissing("sharing.errors.remainingKeysMissing"),
    LoadFailed("sharing.errors.loadFailed"),
    PublicLinkFailed("sharing.errors.publicLinkFailed"),
    PublicLinkRevokeFailed("sharing.errors.publicLinkRevokeFailed"),
}

class ShareProblemException(val problem: ShareProblem, val name: String? = null) : Exception(problem.name)

/**
 * The orchestration behind the web's ShareDialog, collection-rotation.service.ts and the collection half of
 * `changeScheme`: sealing envelopes for friends, rotating a private collection's key on removal, and switching
 * privacy. Each call names the open account; the server stays the authority on who has access.
 */
class SharingStore(
    private val accounts: AccountScope,
    private val service: SharingService,
    private val identity: IdentityStore,
    private val friends: FriendsStore,
    private val pins: FriendKeyPinsStore,
    private val collections: CollectionsStore,
    private val collectionsService: app.parchment.services.library.CollectionsService,
    private val sharedKeys: SharedCollectionKeys,
    private val points: PrivatePointsStore,
) {
    /** Live shares of [collection], leaving out revoked ones. Throws [ShareProblemException] with LoadFailed. */
    suspend fun shares(collection: Collection): List<OutgoingShare> = guard(ShareProblem.LoadFailed) {
        service.sharesFor(it.server, collection.id).filter { share -> share.status != ShareStatus.REVOKED }
    }

    /** Shares [collection] with [friend] as a viewer, sealing the envelope to their trusted keys. */
    suspend fun add(collection: Collection, friend: Friendship) {
        val session = session()
        val keys = try {
            identity.keysForWriting()
        } catch (_: Exception) {
            throw ShareProblemException(ShareProblem.IdentityRequired)
        }
        if (friend.friendEncryptionKey == null) throw ShareProblemException(ShareProblem.MissingFriendKey)
        val trusted = pins.trustedKeys(friend) ?: throw ShareProblemException(ShareProblem.FriendKeysChanged, friendDisplayName(friend))
        val key = if (collection.isPrivate) {
            collectionsService.collectionKey(session.account.userId, collection) ?: throw ShareProblemException(ShareProblem.IdentityRequired)
        } else {
            null
        }
        val grant = CollectionShareGrant(collection.id, collection.scheme, key, collection.metadataKeyVersion)
        val sealed = CollectionShare.seal(grant, keys.encryption.privateKey, Base64Text.decode(trusted.encryptionKey))
        val ownDomain = identity.state.value.domain.orEmpty()
        val federation = if (Handle.isRemote(friend.friendHandle, ownDomain)) {
            val from = identity.state.value.handle ?: throw ShareProblemException(ShareProblem.IdentityRequired)
            Federation.sign(
                "RESOURCE_SHARE",
                from,
                friend.friendHandle,
                JsonObject(
                    linkedMapOf(
                        "resourceType" to JsonPrimitive(ShareResource.COLLECTION),
                        "resourceId" to JsonPrimitive(collection.id),
                        "encryptedData" to JsonPrimitive(sealed.ciphertext),
                        "nonce" to JsonPrimitive(sealed.nonce),
                        "role" to JsonPrimitive(CollectionRole.VIEWER),
                    ),
                ),
                keys.signing.privateKey,
            )
        } else {
            null
        }
        try {
            service.create(session.server, NewShare(friend.friendHandle, collection.id, CollectionRole.VIEWER, sealed.ciphertext, sealed.nonce, federation))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't share ${collection.id}", e)
            throw ShareProblemException(if ((e as? ApiException)?.status == 403) ShareProblem.NotFriends else ShareProblem.CreateFailed)
        }
    }

    suspend fun changeRole(share: OutgoingShare, role: String) = guard(ShareProblem.RoleChangeFailed) {
        service.updateRole(it.server, share.id, role)
    }

    /**
     * A shareable collection just revokes. A private one rotates its key, since the removed person still holds the old
     * one: every point and the metadata move to version + 1 and only the remaining people get the new key.
     */
    suspend fun remove(collection: Collection, share: OutgoingShare, everyone: List<OutgoingShare>) {
        val session = session()
        if (!collection.isPrivate) return guard(ShareProblem.RevokeFailed) { service.revoke(it.server, share.id) }
        val remaining = everyone.filter { it.id != share.id }
        val recipients = trustedRecipients(remaining)
        if (recipients.size != remaining.size) throw ShareProblemException(ShareProblem.RemainingKeysMissing)
        guard(ShareProblem.RevokeFailed) {
            rotateOnce(session, collection, recipients, share.recipientHandle, retryOnConflict = true)
        }
    }

    private suspend fun rotateOnce(session: AccountSession, collection: Collection, recipients: List<ShareRecipient>, revoked: String, retryOnConflict: Boolean) {
        val payload = CollectionRekey.rotation(rekeyInputs(session, collection, recipients), service.encryptedPoints(session.server, collection.id), listOf(revoked))
        try {
            service.rotateKey(session.server, collection.id, payload)
        } catch (e: ApiException) {
            if (e.status != 409 || !retryOnConflict) throw e
            val fresh = collections.fetch(collection.id) ?: throw e
            return rotateOnce(session, fresh, recipients, revoked, retryOnConflict = false)
        }
        refetch(collection.id)
    }

    /** Re-packages the whole collection for [target]. The caller confirms first. Returns the switched collection. */
    suspend fun switchPrivacy(collection: Collection, target: String): Collection? {
        val session = session()
        if (collection.scheme == target) return collection
        return try {
            identity.keysForWriting()
            friends.ensureLoaded()
            val recipients = trustedRecipients(service.sharesFor(session.server, collection.id).filter { it.status != ShareStatus.REVOKED })
            val inputs = rekeyInputs(session, collection, recipients)
            val payload = if (target == CollectionScheme.USER_E2EE) {
                val bookmarks = collectionsService.fetch(session.server, session.account.userId, collection.id)?.bookmarks.orEmpty()
                CollectionRekey.toPrivate(inputs, bookmarks)
            } else {
                CollectionRekey.toShareable(inputs, service.encryptedPoints(session.server, collection.id))
            }
            service.changeScheme(session.server, collection.id, payload)
            refetch(collection.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't switch ${collection.id}'s privacy", e)
            if ((e as? ApiException)?.status == 409) collections.fetch(collection.id)
            null
        }
    }

    /** `POST …/public-link`: the link's URL, the same one again when it already exists. */
    suspend fun createLink(collection: Collection): String = guard(ShareProblem.PublicLinkFailed) {
        val link = service.createCollectionLink(it.server, collection.id)
        collections.upsert(collection.copy(publicToken = link.publicToken, isPublic = true))
        publicLinkUrl(it.server, PublicLinkKind.Collection, link.publicToken)
    }

    suspend fun revokeLink(collection: Collection) = guard(ShareProblem.PublicLinkRevokeFailed) {
        service.revokeCollectionLink(it.server, collection.id)
        collections.upsert(collection.copy(publicToken = null, isPublic = false))
    }

    fun linkUrl(collection: Collection): String? {
        val token = collection.publicToken ?: return null
        val server = accounts.current.value?.server ?: return null
        return publicLinkUrl(server, PublicLinkKind.Collection, token)
    }

    private suspend fun trustedRecipients(shares: List<OutgoingShare>): List<ShareRecipient> {
        friends.ensureLoaded()
        return shares.mapNotNull { share ->
            val friend = friends.byHandle(share.recipientHandle) ?: return@mapNotNull null
            val trusted = pins.trustedKeys(friend) ?: return@mapNotNull null
            ShareRecipient(share.recipientHandle, Base64Text.decode(trusted.encryptionKey))
        }
    }

    private fun rekeyInputs(session: AccountSession, collection: Collection, recipients: List<ShareRecipient>): RekeyInputs {
        val keys = identity.keysForWriting()
        return RekeyInputs(collection, session.account.userId, identity.seedForWriting(), keys.encryption.privateKey, recipients)
    }

    private suspend fun refetch(collectionId: String): Collection? {
        points.clear(collectionId)
        sharedKeys.forget(collectionId)
        return collections.fetch(collectionId)
    }

    private fun session(): AccountSession = accounts.current.value ?: throw ShareProblemException(ShareProblem.IdentityRequired)

    private suspend fun <T> guard(problem: ShareProblem, block: suspend (AccountSession) -> T): T {
        val session = session()
        return try {
            block(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ShareProblemException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sharing call failed: ${problem.name}", e)
            throw ShareProblemException(problem)
        }
    }

    private companion object {
        const val TAG = "SharingStore"
    }
}
