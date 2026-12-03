import Elysia, { t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import * as sharingService from '../../services/sharing/sharing.service'
import * as collectionAccessService from '../../services/library/collection-access.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { ENVELOPE, HANDLE, NONCE, RESOURCE_ID, SIGNATURE } from '../../types/payload-limits.types'

const app = new Elysia({ prefix: '/sharing' }).use(i18nPlugin)

// ============================================================================
// Outgoing Shares
// ============================================================================

/**
 * Get all outgoing shares
 */
app.use(permissions(PermissionId.SHARING_READ)).get(
  '/outgoing',
  async ({ user }) => {
    const shares = await sharingService.getOutgoingShares(user.id)
    return { shares }
  },
  {
    detail: {
      tags: ['Sharing'],
      summary: 'Get all outgoing shares',
    },
  },
)

/**
 * Get shares for a specific resource
 */
app.use(permissions(PermissionId.SHARING_READ)).get(
  '/outgoing/:resourceType/:resourceId',
  async ({ params, user }) => {
    const shares = await sharingService.getSharesForResource(
      user.id,
      params.resourceType as any,
      params.resourceId,
    )
    return { shares }
  },
  {
    params: t.Object({
      resourceType: t.String(),
      resourceId: RESOURCE_ID,
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Get shares for a resource',
    },
  },
)

/**
 * Create a new share
 */
app.use(permissions(PermissionId.SHARING_WRITE)).post(
  '/',
  async ({ body, user, status, t }) => {
    const role = body.role ?? 'viewer'

    if (body.resourceType === 'collection') {
      const { allowed } = await collectionAccessService.canShareCollection(
        user.id,
        body.resourceId,
      )
      if (!allowed) {
        return status(403, { message: t('errors.sharing.collectionNotPermitted') })
      }
    } else if (
      !(await sharingService.ownsResource(user.id, body.resourceType, body.resourceId))
    ) {
      return status(404, { message: t('errors.sharing.resourceNotFound') })
    }

    // Cross-server shares MUST carry a signed v2 envelope — without it
    // the remote peer would reject the inbound message. Fail fast so the
    // caller gets a clear error instead of a half-created share row.
    if (!sharingService.isLocalRecipient(body.recipientHandle)) {
      const missing =
        !body.federationSignature ||
        !body.federationNonce ||
        !body.federationTimestamp
      if (missing) {
        return status(400, {
          message: t('errors.sharing.federationEnvelopeRequired'),
        })
      }
    }

    try {
      return await sharingService.createShare({
        userId: user.id,
        recipientHandle: body.recipientHandle,
        resourceType: body.resourceType,
        resourceId: body.resourceId,
        encryptedData: body.encryptedData,
        nonce: body.nonce,
        role,
        federationSignature: body.federationSignature,
        federationNonce: body.federationNonce,
        federationTimestamp: body.federationTimestamp,
      })
    } catch (err) {
      if (err instanceof sharingService.DuplicateShareError) {
        return status(409, { message: t('errors.sharing.alreadyShared') })
      }
      if (err instanceof sharingService.NotFriendsError) {
        return status(403, { message: t('errors.sharing.notFriends') })
      }
      if (err instanceof sharingService.RemoteShareDeliveryError) {
        return status(502, { message: t('errors.sharing.remoteDeliveryFailed') })
      }
      throw err
    }
  },
  {
    body: t.Object({
      recipientHandle: HANDLE,
      resourceType: t.Union([
        t.Literal('collection'),
        t.Literal('route'),
        t.Literal('map'),
        t.Literal('layer'),
      ]),
      resourceId: RESOURCE_ID,
      encryptedData: t.Optional(ENVELOPE),
      nonce: t.Optional(NONCE),
      role: t.Optional(
        t.Union([t.Literal('viewer'), t.Literal('editor')]),
      ),
      // v2 federation envelope — required for cross-server recipients. The
      // client builds the canonical envelope, signs it with the sender's
      // Ed25519 private key, and submits all three pieces. Same-server
      // shares may omit them.
      federationSignature: t.Optional(SIGNATURE),
      federationNonce: t.Optional(NONCE),
      federationTimestamp: t.Optional(t.String({ maxLength: 64 })),
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Share a resource with a friend',
      description:
        'Collections may be shared by their owner, or by an editor when the resharing policy allows it; other resource types only by their owner. The recipient must be an accepted friend (403 otherwise). Returns 409 when the resource is already shared with the recipient, and 502 when a cross-server share could not be delivered (nothing is stored).',
    },
  },
)

/**
 * Revoke a share
 */
app.use(permissions(PermissionId.SHARING_WRITE)).post(
  '/:shareId/revoke',
  async ({ params, user, status, t }) => {
    const revoked = await sharingService.revokeShare(user.id, params.shareId)
    if (!revoked) {
      return status(404, { message: t('errors.notFound.share') })
    }
    return { success: true }
  },
  {
    params: t.Object({
      shareId: t.String(),
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Revoke a share',
    },
  },
)

/**
 * Replace the envelope (encryptedData + nonce) on an existing share.
 * Called by the owner after updating collection metadata so recipients
 * see the new name/icon on their next refetch.
 */
app.use(permissions(PermissionId.SHARING_WRITE)).put(
  '/envelope',
  async ({ body, user, status, t }) => {
    const updated = await sharingService.updateShareEnvelope(
      user.id,
      body.recipientHandle,
      body.resourceType as any,
      body.resourceId,
      body.encryptedData,
      body.nonce,
    )
    if (!updated) {
      return status(404, { message: t('errors.notFound.share') })
    }
    return updated
  },
  {
    body: t.Object({
      recipientHandle: HANDLE,
      resourceType: t.Union([
        t.Literal('collection'),
        t.Literal('route'),
        t.Literal('map'),
        t.Literal('layer'),
      ]),
      resourceId: RESOURCE_ID,
      encryptedData: ENVELOPE,
      nonce: NONCE,
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Replace an existing share envelope (metadata refresh)',
    },
  },
)

/**
 * Update the role on an existing share (viewer ↔ editor). Preferred over
 * the revoke+recreate pattern since the unique index on the outgoing row
 * would otherwise collide on re-insert.
 */
app.use(permissions(PermissionId.SHARING_WRITE)).patch(
  '/:shareId',
  async ({ params, body, user, status, t }) => {
    const updated = await sharingService.updateShareRole(
      user.id,
      params.shareId,
      body.role,
    )
    if (!updated) {
      return status(404, { message: t('errors.notFound.share') })
    }
    return updated
  },
  {
    params: t.Object({
      shareId: t.String(),
    }),
    body: t.Object({
      role: t.Union([t.Literal('viewer'), t.Literal('editor')]),
    }),
    detail: {
      tags: ['Sharing'],
      summary: "Update an existing share's role",
    },
  },
)

/**
 * Delete a share
 */
app.use(permissions(PermissionId.SHARING_WRITE)).delete(
  '/:shareId',
  async ({ params, user, status, t }) => {
    const deleted = await sharingService.deleteShare(user.id, params.shareId)
    if (!deleted) {
      return status(404, { message: t('errors.notFound.share') })
    }
    return { success: true }
  },
  {
    params: t.Object({
      shareId: t.String(),
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Delete a share',
    },
  },
)

// ============================================================================
// Incoming Shares
// ============================================================================

/**
 * Get all incoming shares
 */
app.use(permissions(PermissionId.SHARING_READ)).get(
  '/incoming',
  async ({ user }) => {
    const shares = await sharingService.getIncomingShares(user.id)
    return { shares }
  },
  {
    detail: {
      tags: ['Sharing'],
      summary: 'Get all incoming shares',
    },
  },
)

/**
 * Get pending incoming shares
 */
app.use(permissions(PermissionId.SHARING_READ)).get(
  '/incoming/pending',
  async ({ user }) => {
    const shares = await sharingService.getPendingIncomingShares(user.id)
    return { shares }
  },
  {
    detail: {
      tags: ['Sharing'],
      summary: 'Get pending incoming shares',
    },
  },
)

/**
 * Accept an incoming share
 */
app.use(permissions(PermissionId.SHARING_WRITE)).post(
  '/incoming/:shareId/accept',
  async ({ params, user, status, t }) => {
    const share = await sharingService.acceptIncomingShare(
      user.id,
      params.shareId,
    )
    if (!share) {
      return status(404, { message: t('errors.notFound.share') })
    }
    return share
  },
  {
    params: t.Object({
      shareId: t.String(),
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Accept an incoming share',
    },
  },
)

/**
 * Reject an incoming share
 */
app.use(permissions(PermissionId.SHARING_WRITE)).post(
  '/incoming/:shareId/reject',
  async ({ params, user, status, t }) => {
    const rejected = await sharingService.rejectIncomingShare(
      user.id,
      params.shareId,
    )
    if (!rejected) {
      return status(404, { message: t('errors.notFound.share') })
    }
    return { success: true }
  },
  {
    params: t.Object({
      shareId: t.String(),
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Reject an incoming share',
    },
  },
)

/**
 * Delete an incoming share
 */
app.use(permissions(PermissionId.SHARING_WRITE)).delete(
  '/incoming/:shareId',
  async ({ params, user, status, t }) => {
    const deleted = await sharingService.deleteIncomingShare(
      user.id,
      params.shareId,
    )
    if (!deleted) {
      return status(404, { message: t('errors.notFound.share') })
    }
    return { success: true }
  },
  {
    params: t.Object({
      shareId: t.String(),
    }),
    detail: {
      tags: ['Sharing'],
      summary: 'Delete an incoming share',
    },
  },
)

export default app


