import { Elysia, t } from 'elysia'
import { getSession, permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import { osmAccountToken, postOsmNote } from '../../services/osm/osm-account.service'
import { resolveWebPlace } from '../../services/web-place/web-place-listings.service'
import {
  commentOnOsmNote,
  fetchOsmNote,
  fetchOsmNotes,
  setOsmNoteStatus,
} from '../../services/osm/osm-notes.service'
import { adaptNoteFeature } from '../../lib/osm/osm-note'
import { withoutBlockedNotes } from '../../lib/moderation/author-key'
import { blockedAuthorKeys, reportedContentKeys } from '../../services/moderation/moderation.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { logError } from '../../lib/logger'
import { makeIpRateLimit } from '../../middleware/rate-limit.middleware'


function notesErrorStatus(error: any): number {
  if (!error.response && error.message?.includes('not configured')) return 503
  return error.response?.status ?? 500
}

/** Logs the upstream failure and answers with its status and a fixed message. */
function notesFailure(error: any, message: string) {
  logError(message, error, { upstreamStatus: error.response?.status })
  return [notesErrorStatus(error), { message }] as const
}

const app = new Elysia({ prefix: '/notes' }).use(makeIpRateLimit({ name: 'notes', limit: 60 }))

// Reads are public; writes get their own instance so the guard cannot reach them.
const writer = new Elysia().use(i18nPlugin).use(permissions(PermissionId.NOTES_WRITE))

/**
 * GET /notes — Fetch notes in a bounding box (public, no auth required).
 */
app.use(getSession).get(
  '/',
  async ({ query, status, user }) => {
    try {
      const { bbox, limit = 100, closed = 7 } = query
      const features = await fetchOsmNotes(bbox, limit, closed)
      const notes = features.map((feature: any) => adaptNoteFeature(feature))
      if (!user) return notes
      const [blocked, reported] = await Promise.all([blockedAuthorKeys(user.id), reportedContentKeys(user.id)])
      return withoutBlockedNotes(notes, blocked, reported)
    } catch (error: any) {
      return status(...notesFailure(error, 'Failed to fetch notes'))
    }
  },
  {
    query: t.Object({
      bbox: t.String(),
      limit: t.Optional(t.Number({ default: 100 })),
      closed: t.Optional(t.Number({ default: 7 })),
    }),
    detail: {
      tags: ['Notes'],
      summary: 'Fetch OSM notes in a bounding box',
      description:
        'Public. When signed in, notes the caller reported or that a user they blocked opened are left out, as are blocked users\' comments.',
    },
  },
)

/**
 * GET /notes/:id — Fetch a single note by ID (public, no auth required).
 */
app.get(
  '/:id',
  async ({ params, status }) => {
    try {
      return adaptNoteFeature(await fetchOsmNote(params.id))
    } catch (error: any) {
      return status(...notesFailure(error, 'Failed to fetch note'))
    }
  },
  {
    params: t.Object({
      id: t.String({ pattern: '^[0-9]+$' }),
    }),
    detail: {
      tags: ['Notes'],
      summary: 'Fetch a single OSM note by ID',
    },
  },
)

/**
 * POST /notes — Create a new note (requires auth). `POST /notes/create` is its
 * deprecated alias for older clients.
 */
for (const [path, deprecated] of [['/', false], ['/create', true]] as const) writer.post(
  path,
  async ({ body, user, status, t }) => {
    const accessToken = await osmAccountToken(user.id)
    if (!accessToken) {
      return status(403, { message: t('errors.osm.notConfigured') })
    }

    try {
      const note = await postOsmNote(accessToken, body.lat, body.lng, body.text)
      if (body.webPlaceId) await resolveWebPlace(body.webPlaceId, 'noted').catch((error) => logError('Failed to resolve a web place', error))
      return adaptNoteFeature(note)
    } catch (error: any) {
      return status(...notesFailure(error, 'Failed to create note'))
    }
  },
  {
    body: t.Object({
      lat: t.Number(),
      lng: t.Number(),
      text: t.String(),
      webPlaceId: t.Optional(t.String({ description: 'The place found on the web this note is about, so it gets no automatic note' })),
    }),
    detail: {
      tags: ['Notes'],
      summary: 'Create a new OSM note',
      deprecated,
    },
  },
)

/**
 * POST /notes/:id/comment — Add a comment to a note (requires auth).
 */
writer.post(
  '/:id/comment',
  async ({ params, body, user, status, t }) => {
    const accessToken = await osmAccountToken(user.id)
    if (!accessToken) {
      return status(403, { message: t('errors.osm.notConfigured') })
    }

    try {
      return adaptNoteFeature(await commentOnOsmNote(accessToken, params.id, body.text))
    } catch (error: any) {
      return status(...notesFailure(error, 'Failed to comment on note'))
    }
  },
  {
    params: t.Object({
      id: t.String({ pattern: '^[0-9]+$' }),
    }),
    body: t.Object({
      text: t.String(),
    }),
    detail: {
      tags: ['Notes'],
      summary: 'Add a comment to an OSM note',
    },
  },
)

/**
 * POST /notes/:id/close — Close/resolve a note (requires auth).
 */
writer.post(
  '/:id/close',
  async ({ params, body, user, status, t }) => {
    const accessToken = await osmAccountToken(user.id)
    if (!accessToken) {
      return status(403, { message: t('errors.osm.notConfigured') })
    }

    try {
      return adaptNoteFeature(await setOsmNoteStatus(accessToken, params.id, 'close', body.text))
    } catch (error: any) {
      return status(...notesFailure(error, 'Failed to close note'))
    }
  },
  {
    params: t.Object({
      id: t.String({ pattern: '^[0-9]+$' }),
    }),
    body: t.Object({
      text: t.Optional(t.String()),
    }),
    detail: {
      tags: ['Notes'],
      summary: 'Close/resolve an OSM note',
    },
  },
)

/**
 * POST /notes/:id/reopen — Reopen a note (requires auth).
 */
writer.post(
  '/:id/reopen',
  async ({ params, body, user, status, t }) => {
    const accessToken = await osmAccountToken(user.id)
    if (!accessToken) {
      return status(403, { message: t('errors.osm.notConfigured') })
    }

    try {
      return adaptNoteFeature(await setOsmNoteStatus(accessToken, params.id, 'reopen', body.text))
    } catch (error: any) {
      return status(...notesFailure(error, 'Failed to reopen note'))
    }
  },
  {
    params: t.Object({
      id: t.String({ pattern: '^[0-9]+$' }),
    }),
    body: t.Object({
      text: t.Optional(t.String()),
    }),
    detail: {
      tags: ['Notes'],
      summary: 'Reopen an OSM note',
    },
  },
)

export default app.use(writer)
