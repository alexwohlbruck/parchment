import { Elysia, t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware.js'
import { PermissionId } from '../../types/auth.types'
import * as savedTripsService from '../../services/library/saved-trips.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { archiveEndpoints } from './archive-endpoints'
import { notFound } from './not-found'
import { NO_CONTENT } from '../../types/api-response.types'
import { jsonResponse, savedTripSchema } from './library.schemas'

// A trip body is a planned-trip snapshot (capped at 512 KB) once sealed.
const MAX_ENVELOPE_LENGTH = 1_000_000

// Reads and writes need different permissions, so each gets its own instance.
const reads = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_READ))

  .get('/', ({ user }) => savedTripsService.getSavedTrips(user.id), {
    detail: {
      tags: ['Library'],
      summary: 'Get saved trips',
      description:
        "The user's saved trips, newest first. Name and trip are end-to-end encrypted; the client decrypts them.",
      responses: { 200: jsonResponse(t.Array(savedTripSchema), 'Every trip the caller saved') },
    },
  })

  .get(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      const trip = await savedTripsService.getSavedTripById(id, user.id)
      if (!trip) {
        return notFound(set, t('errors.library.tripNotFound'))
      }
      return trip
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Get a saved trip by ID',
        responses: { 200: jsonResponse(savedTripSchema, 'The trip') } },
    },
  )

const writes = new Elysia()
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_WRITE))

  .use(
    archiveEndpoints({
      noun: 'trip',
      description:
        'Takes the trip out of the main list without deleting it. Archived ones still come back from the list endpoint, with `archivedAt` set.',
      notFound: 'errors.library.tripNotFound',
      setArchived: savedTripsService.setSavedTripArchived,
      response: savedTripSchema,
    }),
  )

  .post('/', ({ user }) => savedTripsService.createSavedTrip(user.id), {
    detail: {
      tags: ['Library'],
      summary: 'Create a saved trip',
      responses: { 200: jsonResponse(savedTripSchema, 'The new, empty trip') },
      description:
        'Mints an empty row. The client derives the per-trip keys from its id, then fills it with PUT /:id.',
    },
  })

  .put(
    '/:id',
    async ({ params: { id }, body, user, set, t }) => {
      const updated = await savedTripsService.updateSavedTrip(id, user.id, body)
      if (!updated) {
        return notFound(set, t('errors.library.tripNotFound'))
      }
      return updated
    },
    {
      params: t.Object({ id: t.String() }),
      body: t.Object({
        metadataEncrypted: t.Optional(t.String({ maxLength: 10_000 })),
        metadataKeyVersion: t.Optional(t.Number()),
        bodyEncrypted: t.Optional(t.String({ maxLength: MAX_ENVELOPE_LENGTH })),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Update a saved trip',
        description: 'Replaces the encrypted metadata and/or body. Owner-only.',
        responses: { 200: jsonResponse(savedTripSchema, 'The updated trip') },
      },
    },
  )

  .delete(
    '/:id',
    async ({ params: { id }, user, set, t }) => {
      if (!(await savedTripsService.deleteSavedTrip(id, user.id))) {
        return notFound(set, t('errors.library.tripNotFound'))
      }
      set.status = 204
    },
    {
      params: t.Object({ id: t.String() }),
      detail: { tags: ['Library'], summary: 'Delete a saved trip', responses: { 204: NO_CONTENT } },
    },
  )

const tripsRouter = new Elysia({ prefix: '/trips' }).use(reads).use(writes)

export default tripsRouter
