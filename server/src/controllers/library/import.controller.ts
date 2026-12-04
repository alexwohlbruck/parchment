import { Elysia, t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { makeUserRateLimit } from '../../middleware/rate-limit.middleware'
import { PermissionId } from '../../types/auth.types'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import {
  GuideLinkError,
  MAX_GUIDE_PLACES,
  noteImportedPlaces,
  resolveAppleGuide,
  resolveCandidates,
} from '../../services/library/import.service'
import { apiError } from '../../lib/api/api-error'
import { importNotesSchema, jsonResponse } from './library.schemas'

const MAX_BATCH = 25
const MAX_NOTES = 20

const latLng = t.Object({ lat: t.Number({ minimum: -90, maximum: 90 }), lng: t.Number({ minimum: -180, maximum: 180 }) })

const importedPlace = t.Object({
  externalIds: t.Record(t.String(), t.String()),
  name: t.String(),
  address: t.Nullable(t.String()),
  lat: t.Number(),
  lng: t.Number(),
  icon: t.Optional(t.String()),
  iconPack: t.Optional(t.Union([t.Literal('lucide'), t.Literal('maki')])),
  category: t.Optional(t.String()),
})

const resolvedCandidate = t.Object({
  key: t.String(),
  status: t.Union([t.Literal('matched'), t.Literal('located'), t.Literal('guessed'), t.Literal('missing')]),
  place: t.Nullable(importedPlace),
})

const lookupLimit = makeUserRateLimit({ name: 'library-import', limit: 200, windowMs: 10 * 60_000 })

const app = new Elysia({ prefix: '/import' })
  .use(i18nPlugin)
  .use(permissions(PermissionId.LIBRARY_WRITE))
  .use(lookupLimit)

  .post(
    '/resolve',
    ({ body, language }) => resolveCandidates(body.places, { near: body.near, language }),
    {
      body: t.Object({
        places: t.Array(
          t.Object({
            key: t.String(),
            name: t.String({ maxLength: 500 }),
            lat: t.Optional(t.Number({ minimum: -90, maximum: 90 })),
            lng: t.Optional(t.Number({ minimum: -180, maximum: 180 })),
            address: t.Optional(t.String({ maxLength: 500 })),
            googleCid: t.Optional(t.String({ pattern: '^[0-9]{1,20}$' })),
          }),
          { maxItems: MAX_BATCH },
        ),
        near: t.Optional(latLng),
      }),
      response: t.Array(resolvedCandidate),
      detail: {
        tags: ['Library'],
        summary: 'Find saved places from another app on the map',
        description: `Locates up to ${MAX_BATCH} places read from a Google Maps export, by coordinates or by Google's place id, and matches each to an OpenStreetMap place nearby with the same name. \`near\` steers name searches when no place in the batch has coordinates. Nothing is saved.`,
      },
    },
  )

  .post(
    '/apple-guide',
    async ({ body, language, status, t }) => {
      try {
        return await resolveAppleGuide(body.url, { language })
      } catch (error) {
        if (error instanceof GuideLinkError) return status(400, apiError(t('errors.libraryImport.badGuideLink')))
        throw error
      }
    },
    {
      body: t.Object({ url: t.String({ maxLength: 8192 }) }),
      detail: {
        tags: ['Library'],
        summary: 'Read a shared Apple Maps guide',
        description: `Reads a shared Apple Maps guide from its public web page and matches its first ${MAX_GUIDE_PLACES} places to OpenStreetMap places. Nothing is saved.`,
        responses: {
          200: jsonResponse(
            t.Object({ name: t.Nullable(t.String()), places: t.Array(resolvedCandidate) }),
            "The guide's name and its places, matched",
          ),
        },
      },
    },
  )

  .post(
    '/notes',
    async ({ body, user, t }) => ({
      outcomes: await noteImportedPlaces(body.places, user.id, (name) => t('libraryImport.note', { name })),
    }),
    {
      body: t.Object({
        places: t.Array(t.Object({ name: t.String({ minLength: 1, maxLength: 200 }), lat: t.Number(), lng: t.Number() }), {
          maxItems: MAX_NOTES,
        }),
      }),
      detail: {
        tags: ['Library'],
        summary: 'Ask mappers to add imported places',
        description: `Leaves an OpenStreetMap note, as the user's linked OSM account, for each of up to ${MAX_NOTES} places. A place already on the map, or with an open note naming it, is skipped. Outcomes are in request order: noted, mapped, already-noted, no-account or failed.`,
        responses: { 200: jsonResponse(importNotesSchema, 'What happened to each place') },
      },
    },
  )

export default app
