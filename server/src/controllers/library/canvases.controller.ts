import { Elysia, t, status } from 'elysia'
import { permissions } from '../../middleware/auth.middleware.js'
import { PermissionId } from '../../types/auth.types'
import * as canvasesService from '../../services/library/canvases.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { archiveEndpoints } from './archive-endpoints'
import { notFound } from './not-found'
import { canvasBodySchema, canvasSchema, canvasSummarySchema, jsonResponse, publicLinkSchema } from './library.schemas'
import { apiError } from '../../lib/api/api-error'
import { NO_CONTENT } from '../../types/api-response.types'

/**
 * Canvases — user-built maps made of stacked layers.
 *
 * Shaped like the routes controller: create mints an empty row so the client
 * can derive its per-canvas encryption keys, then PUT writes the record. What
 * that record looks like depends on the scheme — cleartext columns for
 * `server-key`, envelopes for `user-e2ee` — and `change-scheme` moves a canvas
 * between the two atomically.
 */
// Reads and writes need different permissions, so each gets its own instance.
const reads = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_READ))

  .get(
    '/',
    async ({ user }) => {
      return await canvasesService.getCanvases(user.id)
    },
    {
      detail: { tags: ['Library'], summary: 'Get all canvases',
        responses: { 200: jsonResponse(t.Array(canvasSchema), 'Every canvas the caller owns') } },
    },
  )

  .get(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      const canvas = await canvasesService.getCanvasById(id, user.id)
      if (!canvas) {
        return notFound(set, t('errors.library.canvasNotFound'))
      }
      return canvas
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Get a canvas by ID',
        responses: { 200: jsonResponse(canvasSchema, 'The canvas') } },
    },
  )

const writes = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_WRITE))

  .use(
    archiveEndpoints({
      noun: 'canvas',
      description:
        'Takes the canvas off the map and out of the main list without deleting it. Archived ones still come back from the list endpoint, with `archivedAt` set.',
      notFound: 'errors.library.canvasNotFound',
      setArchived: canvasesService.setCanvasArchived,
      response: canvasSummarySchema,
    }),
  )

  .post(
    '/',
    async ({ body, user }) => {
      return await canvasesService.createCanvas({ ...body, userId: user.id })
    },
    {
      body: t.Object({
        scheme: t.Optional(
          t.Union([t.Literal('server-key'), t.Literal('user-e2ee')]),
        ),
        isPublic: t.Optional(t.Boolean()),
      }),
      detail: { tags: ['Library'], summary: 'Create a canvas',
        responses: { 200: jsonResponse(canvasSchema, 'The new canvas') } },
    },
  )

  .put(
    '/:id',
    async ({ params: { id }, body, user, set, t }) => {
      const updated = await canvasesService.updateCanvas(id, user.id, body)
      if (!updated) {
        return notFound(set, t('errors.library.canvasNotFound'))
      }
      return updated
    },
    {
      params: t.Object({ id: t.String() }),
      body: t.Object({
        isPublic: t.Optional(t.Boolean()),
        // server-key metadata. Nullable so a scheme switch can clear it.
        name: t.Optional(t.Union([t.String(), t.Null()])),
        description: t.Optional(t.Union([t.String(), t.Null()])),
        icon: t.Optional(t.Union([t.String(), t.Null()])),
        iconColor: t.Optional(t.Union([t.String(), t.Null()])),
        // The body is a document, not a queried structure — see the schema
        // header. Validating its shape here would only duplicate the client's
        // own types and go stale the first time a layer kind is added.
        body: t.Optional(t.Union([canvasBodySchema, t.Null()])),
        metadataEncrypted: t.Optional(t.Union([t.String(), t.Null()])),
        metadataKeyVersion: t.Optional(t.Number()),
        bodyEncrypted: t.Optional(t.Union([t.String(), t.Null()])),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Update a canvas',
        responses: { 200: jsonResponse(canvasSummarySchema, 'The canvas without its body') },
        description:
          'Returns the canvas without its body: a canvas saves itself as it ' +
          'is edited, and the document it has just sent is the one thing the ' +
          'client already holds. Read it back with GET /canvases/:id.',
      },
    },
  )

  // Move a canvas between encryption schemes. The client re-packages the
  // whole record under the target scheme — it holds the only keys — and the
  // server swaps it in atomically. Owner only.
  .post(
    '/:id/change-scheme',
    async ({ params: { id }, body, user, set, t }) => {
      try {
        const updated = await canvasesService.changeCanvasScheme({
          canvasId: id,
          userId: user.id,
          ...body,
        })
        if (!updated) {
          return notFound(set, t('errors.library.canvasNotFound'))
        }
        return updated
      } catch (err) {
        if (err instanceof canvasesService.SchemeAlreadySetError) {
          set.status = 400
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
        name: t.Optional(t.Union([t.String(), t.Null()])),
        description: t.Optional(t.Union([t.String(), t.Null()])),
        icon: t.Optional(t.Union([t.String(), t.Null()])),
        iconColor: t.Optional(t.Union([t.String(), t.Null()])),
        body: t.Optional(t.Union([canvasBodySchema, t.Null()])),
        metadataEncrypted: t.Optional(t.Union([t.String(), t.Null()])),
        metadataKeyVersion: t.Optional(t.Number()),
        bodyEncrypted: t.Optional(t.Union([t.String(), t.Null()])),
      }),
      detail: { tags: ['Library'], summary: 'Change a canvas encryption scheme',
        responses: { 200: jsonResponse(canvasSchema, 'The canvas under its new scheme') } },
    },
  )

  // Public links. Server-key only — see the service.
  .post(
    '/:id/public-link',
    async ({ params: { id }, user, set, t }) => {
      try {
        const link = await canvasesService.createPublicLink(id, user.id)
        if (!link) {
          return notFound(set, t('errors.library.canvasNotFound'))
        }
        return link
      } catch (err) {
        if (err instanceof canvasesService.PublicLinkNotAllowedOnE2eeError) {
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
        summary: 'Create a public link for a canvas',
        responses: { 200: jsonResponse(publicLinkSchema, 'The public link, or the existing one if already minted') },
      },
    },
  )

  .delete(
    '/:id/public-link',
    async ({ params: { id }, user, set, t }) => {
      const revoked = await canvasesService.revokePublicLink(id, user.id)
      if (!revoked) {
        return notFound(set, t('errors.library.canvasNotFound'))
      }
      return status(204)
    },
    {
      params: t.Object({ id: t.String() }),
      detail: {
        tags: ['Library'],
        summary: 'Revoke a canvas public link',
        responses: { 204: NO_CONTENT },
      },
    },
  )

  .delete(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      const deleted = await canvasesService.deleteCanvas(id, user.id)
      if (!deleted) {
        return notFound(set, t('errors.library.canvasNotFound'))
      }
      return status(204)
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Delete a canvas', responses: { 204: NO_CONTENT } },
    },
  )

const canvasesRouter = new Elysia({ prefix: '/canvases' }).use(reads).use(writes)

export default canvasesRouter
