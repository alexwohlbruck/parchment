import { Elysia, t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware.js'
import { PermissionId } from '../../types/auth.types'
import * as routesService from '../../services/library/routes.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { archiveEndpoints } from './archive-endpoints'
import { notFound } from './not-found'
import { jsonResponse, publicLinkSchema, routeBodySchema, routeSchema } from './library.schemas'
import { apiError } from '../../lib/api/api-error'
import { NO_CONTENT } from '../../types/api-response.types'

// Reads and writes need different permissions, so each gets its own instance.
const reads = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_READ))

  // All custom routes owned by the authenticated user.
  .get(
    '/',
    async ({ user }) => {
      return await routesService.getRoutes(user.id)
    },
    {
      detail: { tags: ['Library'], summary: 'Get all custom routes',
        responses: { 200: jsonResponse(t.Array(routeSchema), 'Every route the caller owns') } },
    },
  )

  .get(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      const route = await routesService.getRouteById(id, user.id)
      if (!route) {
        return notFound(set, t('errors.library.routeNotFound'))
      }
      return route
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Get a custom route by ID',
        responses: { 200: jsonResponse(routeSchema, 'The route') } },
    },
  )

const writes = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_WRITE))

  .use(
    archiveEndpoints({
      noun: 'route',
      description:
        'Takes the route off the map and out of the main list without deleting it. Archived ones still come back from the list endpoint, with `archivedAt` set.',
      notFound: 'errors.library.routeNotFound',
      setArchived: routesService.setRouteArchived,
      response: routeSchema,
    }),
  )

  // Create a route. Two-step like collections: this mints the row (so the
  // client knows the id to derive the per-route metadata/content key), then
  // the client PUTs the encrypted metadata + body.
  .post(
    '/',
    async ({ body, user }) => {
      return await routesService.createRoute({ ...body, userId: user.id })
    },
    {
      body: t.Object({
        mode: t.Optional(
          t.Union([
            t.Literal('walking'),
            t.Literal('cycling'),
            t.Literal('driving'),
          ]),
        ),
        scheme: t.Optional(
          t.Union([t.Literal('server-key'), t.Literal('user-e2ee')]),
        ),
        isPublic: t.Optional(t.Boolean()),
      }),
      detail: { tags: ['Library'], summary: 'Create a custom route',
        responses: { 200: jsonResponse(routeSchema, 'The new route') } },
    },
  )

  // Update metadata envelope, mode, body/stats (server-key) or encrypted
  // body (user-e2ee), or isPublic. Owner-only.
  .put(
    '/:id',
    async ({ params: { id }, body, user, set, t }) => {
      const updated = await routesService.updateRoute(id, user.id, body)
      if (!updated) {
        return notFound(set, t('errors.library.routeUpdateFailed'))
      }
      return updated
    },
    {
      params: t.Object({ id: t.String() }),
      body: t.Object({
        mode: t.Optional(
          t.Union([
            t.Literal('walking'),
            t.Literal('cycling'),
            t.Literal('driving'),
          ]),
        ),
        isPublic: t.Optional(t.Boolean()),
        metadataEncrypted: t.Optional(t.String()),
        metadataKeyVersion: t.Optional(t.Number()),
        // jsonb body for server-key routes
        body: t.Optional(t.Nullable(routeBodySchema)),
        distance: t.Optional(t.Nullable(t.Number())),
        duration: t.Optional(t.Nullable(t.Number())),
        elevationGain: t.Optional(t.Nullable(t.Number())),
        elevationLoss: t.Optional(t.Nullable(t.Number())),
        // encrypted body for user-e2ee routes
        bodyEncrypted: t.Optional(t.Nullable(t.String())),
        bodyNonce: t.Optional(t.Nullable(t.String())),
      }),
      detail: { tags: ['Library'], summary: 'Update a custom route',
        responses: { 200: jsonResponse(routeSchema, 'The updated route') } },
    },
  )

  .delete(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      const deleted = await routesService.deleteRoute(id, user.id)
      if (!deleted) {
        return notFound(set, t('errors.library.routeDeleteFailed'))
      }
      set.status = 204
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Delete a custom route', responses: { 204: NO_CONTENT } },
    },
  )

  // Mint a public-link token. Owner-only, server-key only.
  .post(
    '/:id/public-link',
    async ({ params: { id }, user, set, t }) => {
      try {
        const result = await routesService.createPublicLink(id, user.id)
        if (!result) {
          return notFound(set, t('errors.library.routeNotFound'))
        }
        return result
      } catch (err) {
        if (err instanceof routesService.PublicLinkNotAllowedOnE2eeError) {
          set.status = 400
          return apiError(err.message)
        }
        throw err
      }
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Mint a public link for a route',
        responses: { 200: jsonResponse(publicLinkSchema, 'The public link, or the existing one if already minted') } },
    },
  )

  .delete(
    '/:id/public-link',
    async ({ params: { id }, user, set, t }) => {
      const revoked = await routesService.revokePublicLink(id, user.id)
      if (!revoked) {
        return notFound(set, t('errors.library.routeNotFound'))
      }
      set.status = 204
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Revoke a route public link', responses: { 204: NO_CONTENT } },
    },
  )

const routesRouter = new Elysia({ prefix: '/routes' }).use(reads).use(writes)

export default routesRouter
