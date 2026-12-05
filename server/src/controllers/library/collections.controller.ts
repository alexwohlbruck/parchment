import { Elysia, t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware.js'
import { PermissionId } from '../../types/auth.types'
import * as collectionsService from '../../services/library/collections.service'
import * as collectionErrors from '../../services/library/collection.errors'
import * as collectionRotationService from '../../services/library/collection-rotation.service'
import * as collectionSchemeService from '../../services/library/collection-scheme.service'
import * as collectionPublicLinkService from '../../services/library/collection-public-link.service'
import * as encryptedPointsService from '../../services/library/encrypted-points.service'
import * as collectionAccessService from '../../services/library/collection-access.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { logError } from '../../lib/logger'
import { archiveEndpoints } from './archive-endpoints'
import {
  ENVELOPE,
  HANDLE,
  KEY_VERSION,
  MAX_BATCH,
  NONCE,
} from '../../types/payload-limits.types'
import { notFound } from './not-found'
import { apiError } from '../../lib/api/api-error'
import { NO_CONTENT } from '../../types/api-response.types'
import {
  collectionArchiveSchema,
  collectionForUserSchema,
  collectionSchema,
  collectionWithBookmarksSchema,
  encryptedPointSchema,
  jsonResponse,
  publicLinkSchema,
  sharedCollectionSchema,
} from './library.schemas'

const collectionMetadata = {
  name: t.Optional(t.String()),
  description: t.Optional(t.String()),
  icon: t.Optional(t.String()),
  iconPack: t.Optional(t.Union([t.Literal('lucide'), t.Literal('maki')])),
  iconColor: t.Optional(t.String()),
}

// Reads and writes need different permissions, so each gets its own instance.
const reads = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_READ))

  // Get all collections for the authenticated user
  .get(
    '/',
    async ({ user }) => {
      return await collectionsService.getCollections(user.id)
    },
    {
      detail: {
        tags: ['Library'],
        summary: 'Get all collections',
        responses: { 200: jsonResponse(t.Array(collectionForUserSchema), 'Every collection the caller owns') },
      },
    },
  )

  // Collections the caller has been granted access to by someone else.
  // Owner is somebody else; the returned `role` tells the client whether
  // write actions should be enabled in the UI.
  .get(
    '/shared-with-me',
    async ({ user }) => {
      const items = await collectionsService.getSharedCollections(user.id)
      return items
    },
    {
      detail: {
        tags: ['Library'],
        summary: 'List collections shared to the caller',
        responses: { 200: jsonResponse(t.Array(sharedCollectionSchema), 'Collections others have shared with the caller') },
      },
    },
  )

  // Get a single collection by ID. Returns the row with an extra `role`
  // field of 'owner' | 'editor' | 'viewer' — clients use it to gate write
  // UI. Responds 404 when the caller neither owns nor has an active share.
  .get(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      const collection = await collectionsService.getAccessibleCollection(
        id,
        user.id,
      )
      if (!collection) {
        return notFound(set, t('errors.library.collectionNotFound'))
      }

      // Bookmarks live on the owning user's rows — use the owner's id when
      // the caller is a recipient so the join finds the plaintext rows.
      // For user-e2ee collections bookmarks is empty (encrypted_points is
      // the storage); the client fetches those separately.
      const bookmarks = await collectionsService.getBookmarksInCollection(
        id,
        collection.userId,
      )

      return {
        ...collection,
        bookmarks,
      }
    },
    {
      params: t.Object({
        id: t.String(),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Get a collection by ID',
        responses: { 200: jsonResponse(collectionWithBookmarksSchema, "The collection, the caller's role on it and its bookmarks") },
      },
    },
  )

  // Encrypted points of a collection the caller owns or has been shared.
  // Rows live under the owner's id; readers decrypt with the shared key.
  .get(
    '/:id/encrypted-points',
    async ({ params: { id }, user, set, t }) => {
      const collection = await collectionsService.getAccessibleCollection(
        id,
        user.id,
      )
      if (!collection) {
        return notFound(set, t('errors.library.collectionNotFound'))
      }
      const points = await encryptedPointsService.getEncryptedPointsInCollection(
        id,
        collection.userId,
      )
      return { points }
    },
    {
      params: t.Object({
        id: t.String(),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Get encrypted points in a collection',
        responses: { 200: jsonResponse(t.Object({ points: t.Array(encryptedPointSchema) }), "The collection's encrypted points") },
      },
    },
  )

const writes = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_WRITE))

  .post(
    '/',
    async ({ body, user, set }) => {
      try {
        return await collectionsService.createCollection({
          ...body,
          userId: user.id,
        })
      } catch (err) {
        if (err instanceof collectionErrors.PlaintextMetadataOnE2eeError) {
          set.status = 400
          return apiError(err.message)
        }
        throw err
      }
    },
    {
      body: t.Object({
        ...collectionMetadata,
        scheme: t.Optional(
          t.Union([t.Literal('server-key'), t.Literal('user-e2ee')]),
        ),
        metadataEncrypted: t.Optional(ENVELOPE),
        metadataKeyVersion: t.Optional(KEY_VERSION),
        isPublic: t.Optional(t.Boolean()),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Create a new collection',
        responses: { 200: jsonResponse(collectionSchema, 'The new collection') },
        description:
          'Creates a collection, `server-key` unless `scheme` says otherwise. A server-key collection takes cleartext metadata. A user-e2ee collection takes none: the client seals it with `PUT /:id` once the id exists, and cleartext fields are rejected with 400.',
      },
    },
  )

  // Update an existing collection. Metadata goes in the form the
  // collection's scheme stores: cleartext fields for server-key, the
  // `metadataEncrypted` envelope for user-e2ee. Owner or editor may write;
  // viewers get 403.
  .put(
    '/:id',
    async ({ params: { id }, body, user, set, t }) => {
      try {
        const role = await collectionAccessService.requireWriteAccessToCollection(
          user.id,
          id,
        )
        // Only the owner can flip the `isPublic` flag — that's a privilege
        // bit, not a content edit. Editors can update the encrypted
        // metadata envelope only.
        const updates =
          role === 'owner' ? body : { ...body, isPublic: undefined }
        const updated = await collectionsService.updateCollection(
          id,
          // Always pass the collection's true owner id so the WHERE clause
          // finds the row — the role check above guarantees the caller is
          // allowed to write.
          role === 'owner' ? user.id : (await collectionsService
            .getAccessibleCollection(id, user.id))!.userId,
          updates,
        )
        if (!updated) {
          return notFound(set, t('errors.library.collectionUpdateFailed'))
        }
        return updated
      } catch (err) {
        if (err instanceof collectionAccessService.CollectionAccessDeniedError) {
          return notFound(set, t('errors.library.collectionNotFound'))
        }
        if (err instanceof collectionAccessService.InsufficientRoleError) {
          set.status = 403
          return apiError(t('errors.library.collectionViewerReadOnly'))
        }
        if (err instanceof collectionErrors.PlaintextMetadataOnE2eeError) {
          set.status = 400
          return apiError(err.message)
        }
        throw err
      }
    },
    {
      params: t.Object({
        id: t.String(),
      }),
      body: t.Object({
        ...collectionMetadata,
        metadataEncrypted: t.Optional(ENVELOPE),
        isPublic: t.Optional(t.Boolean()),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Update a collection',
        responses: { 200: jsonResponse(collectionSchema, 'The updated collection') },
        description:
          'Server-key collections take cleartext metadata, which also clears any legacy envelope. User-e2ee collections take only `metadataEncrypted`; cleartext fields are rejected with 400.',
      },
    },
  )

  // Delete a collection
  .delete(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      try {
        const deleted = await collectionsService.deleteCollection(id, user.id)
        if (!deleted) {
          return notFound(set, t('errors.library.collectionDeleteFailed'))
        }
        set.status = 204
      } catch (err) {
        logError('Collection delete failed', err, { id })
        set.status = 400
        return apiError(t('errors.library.collectionDeleteFailed'))
      }
    },
    {
      params: t.Object({
        id: t.String(),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Delete a collection',
        responses: { 204: NO_CONTENT },
      },
    },
  )

  .use(
    archiveEndpoints({
      noun: 'collection',
      description:
        'Files the collection away for the caller only: owners and share recipients each keep their own archive. Archived collections still come back from the list endpoints, with `archivedAt` set.',
      notFound: 'errors.library.collectionNotFound',
      setArchived: collectionsService.setCollectionArchived,
      response: collectionArchiveSchema,
    }),
  )

  // Change a collection's encryption scheme atomically. The client
  // packages the whole migration (re-encrypted or decrypted point set
  // under the new scheme + rewrapped share envelopes + new metadata
  // envelope) and the server applies it in one transaction. Owner only.
  .post(
    '/:id/change-scheme',
    async ({ params: { id }, body, user, set, t }) => {
      try {
        const updated = await collectionSchemeService.changeCollectionScheme({
          collectionId: id,
          userId: user.id,
          targetScheme: body.targetScheme,
          newMetadataEncrypted: body.newMetadataEncrypted,
          metadata: body.metadata,
          newMetadataKeyVersion: body.newMetadataKeyVersion,
          newEncryptedPoints: body.newEncryptedPoints,
          newBookmarks: body.newBookmarks,
          updatedShareEnvelopes: body.updatedShareEnvelopes,
          expectedUpdatedAt: body.expectedUpdatedAt,
        })
        if (!updated) {
          return notFound(set, t('errors.library.collectionNotFound'))
        }
        return updated
      } catch (err) {
        if (
          err instanceof collectionErrors.SchemeAlreadySetError ||
          err instanceof collectionErrors.SchemeChangeMetadataError
        ) {
          set.status = 400
          return apiError(err.message)
        }
        if (err instanceof collectionErrors.CollectionVersionConflictError) {
          set.status = 409
          return apiError(err.message)
        }
        throw err
      }
    },
    {
      params: t.Object({ id: t.String() }),
      body: t.Object({
        targetScheme: t.Union([
          t.Literal('server-key'),
          t.Literal('user-e2ee'),
        ]),
        newMetadataEncrypted: t.Optional(ENVELOPE),
        metadata: t.Optional(t.Object(collectionMetadata)),
        newMetadataKeyVersion: KEY_VERSION,
        expectedUpdatedAt: t.Optional(t.String()),
        newEncryptedPoints: t.Optional(
          t.Array(
            t.Object({
              id: t.Optional(t.String()),
              encryptedData: ENVELOPE,
              nonce: NONCE,
            }),
            { maxItems: MAX_BATCH },
          ),
        ),
        newBookmarks: t.Optional(
          t.Array(
            t.Object({
              id: t.Optional(t.String()),
              externalIds: t.Record(t.String(), t.String()),
              name: t.String(),
              address: t.Optional(t.Nullable(t.String())),
              lat: t.Number(),
              lng: t.Number(),
              icon: t.Optional(t.String()),
              iconPack: t.Optional(
                t.Union([t.Literal('lucide'), t.Literal('maki')]),
              ),
              iconColor: t.Optional(t.String()),
              frequentType: t.Optional(t.Nullable(t.String())),
            }),
            { maxItems: MAX_BATCH },
          ),
        ),
        updatedShareEnvelopes: t.Array(
          t.Object({
            recipientHandle: HANDLE,
            encryptedData: ENVELOPE,
            nonce: NONCE,
          }),
          { maxItems: MAX_BATCH },
        ),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Change a collection\'s encryption scheme',
        responses: { 200: jsonResponse(collectionSchema, 'The collection under its new scheme') },
        description:
          'Metadata moves with the scheme: upgrading to user-e2ee requires `newMetadataEncrypted` and clears the cleartext fields; downgrading to server-key requires `metadata` and clears the envelope.',
      },
    },
  )

  // Rotate the collection's encryption key. Atomic transaction that
  // swaps metadata + every encrypted point + every remaining share's
  // rewrapped envelope, and deletes revoked recipients' shares. Owner
  // only. See `rotateCollectionKey` in the service for the full contract.
  //
  // The client stages the whole rotation under a fresh key before
  // calling this endpoint — the server never touches plaintext.
  .post(
    '/:id/rotate-key',
    async ({ params: { id }, body, user, set, t }) => {
      try {
        const updated = await collectionRotationService.rotateCollectionKey({
          collectionId: id,
          userId: user.id,
          newMetadataEncrypted: body.newMetadataEncrypted,
          newMetadataKeyVersion: body.newMetadataKeyVersion,
          newEncryptedPoints: body.newEncryptedPoints,
          updatedShareEnvelopes: body.updatedShareEnvelopes,
          revokeRecipientHandles: body.revokeRecipientHandles,
        })
        if (!updated) {
          return notFound(set, t('errors.library.collectionNotFound'))
        }
        return updated
      } catch (err) {
        if (err instanceof collectionErrors.RotationVersionError) {
          set.status = 400
          return apiError(err.message)
        }
        if (err instanceof collectionErrors.RotationStaleError) {
          set.status = 409
          return apiError(err.message)
        }
        throw err
      }
    },
    {
      params: t.Object({ id: t.String() }),
      body: t.Object({
        newMetadataEncrypted: ENVELOPE,
        newMetadataKeyVersion: KEY_VERSION,
        newEncryptedPoints: t.Array(
          t.Object({
            id: t.String(),
            encryptedData: ENVELOPE,
            nonce: NONCE,
          }),
          { maxItems: MAX_BATCH },
        ),
        updatedShareEnvelopes: t.Array(
          t.Object({
            recipientHandle: HANDLE,
            encryptedData: ENVELOPE,
            nonce: NONCE,
          }),
          { maxItems: MAX_BATCH },
        ),
        revokeRecipientHandles: t.Array(HANDLE, { maxItems: MAX_BATCH }),
      }),
      detail: {
        tags: ['Library'],
        summary:
          'Rotate the collection key: re-encrypt content, rewrap remaining shares, drop revoked',
        description:
          'The bundle must carry every stored point by id and an envelope for every recipient not being revoked; otherwise nothing changes and the response is 409.',
        responses: { 200: jsonResponse(collectionSchema, 'The collection under its new key') },
      },
    },
  )

  // Mint a public-link token on a collection. Owner only, server-key
  // only. Returns the token on success; 400 for user-e2ee; 404 if the
  // caller doesn't own the collection.
  .post(
    '/:id/public-link',
    async ({ params: { id }, user, set, t }) => {
      try {
        const result = await collectionPublicLinkService.createPublicLink(id, user.id)
        if (!result) {
          return notFound(set, t('errors.library.collectionNotFound'))
        }
        return result
      } catch (err) {
        if (err instanceof collectionErrors.PublicLinkNotAllowedOnE2eeError) {
          set.status = 400
          return apiError(err.message)
        }
        throw err
      }
    },
    {
      params: t.Object({ id: t.String() }),
      detail: {
        tags: ['Library'],
        summary: 'Mint a public-link token for this collection',
        responses: { 200: jsonResponse(publicLinkSchema, 'The public link, or the existing one if already minted') },
      },
    },
  )

  // Revoke the public-link token. Owner only. Idempotent: 204 even if
  // no token was set.
  .delete(
    '/:id/public-link',
    async ({ params: { id }, user, set, t }) => {
      const revoked = await collectionPublicLinkService.revokePublicLink(id, user.id)
      if (!revoked) {
        return notFound(set, t('errors.library.collectionNotFound'))
      }
      set.status = 204
    },
    {
      params: t.Object({ id: t.String() }),
      detail: {
        tags: ['Library'],
        summary: 'Revoke the public-link token for this collection',
        responses: { 204: NO_CONTENT },
      },
    },
  )

  // Create encrypted point in a collection. Editor or owner only.
  .post(
    '/:id/encrypted-points',
    async ({ params: { id }, body, user, set, t }) => {
      try {
        await collectionAccessService.requireWriteAccessToCollection(user.id, id)
        const point = await encryptedPointsService.createEncryptedPoint({
          collectionId: id,
          // Point rows are written under the collection owner's id so the
          // existing owner-scoped reads still join correctly when an editor
          // is the one creating the row.
          userId: (await collectionsService.getAccessibleCollection(
            id,
            user.id,
          ))!.userId,
          id: body.id,
          encryptedData: body.encryptedData,
          nonce: body.nonce,
        })
        return point
      } catch (err) {
        if (err instanceof collectionAccessService.CollectionAccessDeniedError) {
          return notFound(set, t('errors.library.collectionNotFound'))
        }
        if (err instanceof collectionAccessService.InsufficientRoleError) {
          set.status = 403
          return apiError(t('errors.library.collectionPointsViewerReadOnly'))
        }
        logError('Encrypted point create failed', err, { id })
        set.status = 400
        return apiError(t('errors.library.pointCreateFailed'))
      }
    },
    {
      params: t.Object({
        id: t.String(),
      }),
      body: t.Object({
        id: t.Optional(t.String({ minLength: 8, maxLength: 64 })),
        encryptedData: ENVELOPE,
        nonce: NONCE,
      }),
      detail: {
        tags: ['Library'],
        summary: 'Create an encrypted point',
        description:
          'Pass `id` when the envelope was sealed with it: the point AAD binds the point id, so the client mints it before encrypting.',
        responses: { 200: jsonResponse(encryptedPointSchema, 'The new point') },
      },
    },
  )

  // Update an encrypted point. Editor or owner only.
  .put(
    '/:id/encrypted-points/:pointId',
    async ({ params, body, user, set, t }) => {
      try {
        await collectionAccessService.requireWriteAccessToCollection(user.id, params.id)
        const ownerId = (await collectionsService.getAccessibleCollection(
          params.id,
          user.id,
        ))!.userId
        const point = await encryptedPointsService.updateEncryptedPoint(
          params.pointId,
          params.id,
          ownerId,
          body.encryptedData,
          body.nonce,
        )
        if (!point) {
          return notFound(set, t('errors.library.pointNotFound'))
        }
        return point
      } catch (err) {
        if (err instanceof collectionAccessService.CollectionAccessDeniedError) {
          return notFound(set, t('errors.library.collectionNotFound'))
        }
        if (err instanceof collectionAccessService.InsufficientRoleError) {
          set.status = 403
          return apiError(t('errors.library.collectionPointsViewerReadOnly'))
        }
        throw err
      }
    },
    {
      params: t.Object({
        id: t.String(),
        pointId: t.String(),
      }),
      body: t.Object({
        encryptedData: ENVELOPE,
        nonce: NONCE,
      }),
      detail: {
        tags: ['Library'],
        summary: 'Update an encrypted point',
        responses: { 200: jsonResponse(encryptedPointSchema, 'The updated point') },
      },
    },
  )

  // Delete an encrypted point. Editor or owner only.
  .delete(
    '/:id/encrypted-points/:pointId',
    async ({ params, user, set, t }) => {
      try {
        await collectionAccessService.requireWriteAccessToCollection(user.id, params.id)
        const ownerId = (await collectionsService.getAccessibleCollection(
          params.id,
          user.id,
        ))!.userId
        const deleted = await encryptedPointsService.deleteEncryptedPoint(
          params.pointId,
          params.id,
          ownerId,
        )
        if (!deleted) {
          return notFound(set, t('errors.library.pointNotFound'))
        }
        set.status = 204
      } catch (err) {
        if (err instanceof collectionAccessService.CollectionAccessDeniedError) {
          return notFound(set, t('errors.library.collectionNotFound'))
        }
        if (err instanceof collectionAccessService.InsufficientRoleError) {
          set.status = 403
          return apiError(t('errors.library.collectionPointsViewerReadOnly'))
        }
        throw err
      }
    },
    {
      params: t.Object({
        id: t.String(),
        pointId: t.String(),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Delete an encrypted point',
        responses: { 204: NO_CONTENT },
      },
    },
  )

const collectionsRouter = new Elysia({ prefix: '/collections' }).use(reads).use(writes)

export default collectionsRouter
