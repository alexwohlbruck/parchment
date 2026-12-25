import { Elysia, t } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { bySession, byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import { InflightLimiter } from '../../lib/http/inflight-limiter'
import { releaseWhenDone } from '../../lib/http/release-when-done'
import {
  CORRIDOR_BUFFER_RANGE,
  CORRIDOR_MAX_POINTS,
  PACK_MAX_TILES,
} from '../../lib/tiles/raster-pack'
import { createRasterPack, getRasterPack, getRasterPackFile } from '../../services/tiles/raster-pack.service'
import { ErrorResponseSchema, jsonResponse } from '../../types/api-response.types'

const DAY = 24 * 60 * 60_000
const TEN_MINUTES = 10 * 60_000
const createLimit = rateLimitHandler({ name: 'raster-packs-day', limit: 20, windowMs: DAY }, byUser)
const statusLimit = rateLimitHandler({ name: 'raster-pack-status-10m', limit: 600, windowMs: TEN_MINUTES }, bySession)
const fileLimit = rateLimitHandler({ name: 'raster-pack-file-10m', limit: 120, windowMs: TEN_MINUTES }, bySession)
const downloads = new InflightLimiter(2)

const LIMITS =
  `At most ${PACK_MAX_TILES.toLocaleString('en-US')} tiles and 1.5 GB a pack, and 20 new packs a day per user. ` +
  'Identical requests share one pack, so asking again for a pack already made costs nothing to render but still counts.'

const createBody = t.Object({
  bounds: t.Optional(t.Object({
    west: t.Number(), south: t.Number(), east: t.Number(), north: t.Number(),
  }, { description: 'The area in degrees. Snapped out to whole z12 tiles so nearby areas share a pack.' })),
  corridor: t.Optional(t.Object({
    polyline: t.Array(t.Tuple([t.Number(), t.Number()]), { minItems: 2, maxItems: CORRIDOR_MAX_POINTS, description: 'The route as `[lng, lat]` points.' }),
    bufferMetres: t.Number({ minimum: CORRIDOR_BUFFER_RANGE.min, maximum: CORRIDOR_BUFFER_RANGE.max, description: 'Metres either side of the route.' }),
  })),
  variant: t.String({ description: 'A manifest variant, such as `watch-light` or `outdoors-light-ft`.' }),
  scale: t.Optional(t.Number({ description: '1 or 2 (default 2).' })),
  format: t.Optional(t.Union([t.Literal('webp'), t.Literal('png')], { description: 'Tile format inside the archive (default `webp`; the Apple Watch reads `png`).' })),
  minZoom: t.Optional(t.Integer({ minimum: 0, maximum: 18, description: 'Default 10 for an area, 12 for a corridor.' })),
  maxZoom: t.Optional(t.Integer({ minimum: 0, maximum: 18, description: 'Default 16; 17 for an area under 4 km².' })),
})

const createdSchema = t.Object({
  packId: t.String(),
  tileCount: t.Integer(),
  estimatedBytes: t.Integer({ description: 'A slight overestimate of the archive\'s size.' }),
})

const tooLargeSchema = t.Object({
  message: t.String(),
  tileCount: t.Optional(t.Integer()),
  estimatedBytes: t.Optional(t.Integer()),
})

const statusSchema = t.Object({
  status: t.Union([t.Literal('queued'), t.Literal('rendering'), t.Literal('ready'), t.Literal('failed')]),
  progress: t.Number({ description: '0–1, tiles rendered of the pack\'s total.' }),
  bytes: t.Nullable(t.Integer({ description: 'The archive\'s size once ready.' })),
  version: t.String({ description: 'The manifest version its tiles were drawn from.' }),
})

const errors = {
  401: jsonResponse(ErrorResponseSchema, 'No session'),
  403: jsonResponse(ErrorResponseSchema, 'A scoped API token; packs need a full session'),
  429: jsonResponse(ErrorResponseSchema, 'Over the limit; retry after `Retry-After` seconds'),
  503: jsonResponse(ErrorResponseSchema, 'The renderer is busy, full or down; retry after `Retry-After` seconds'),
}

const app = new Elysia({ prefix: '/tiles/raster/packs' })
  .use(i18nPlugin)
  .use(requireAuth)
  .onBeforeHandle(({ scopes, status, t }) => {
    if (scopes) return status(403, { message: t('errors.auth.tokenNotAllowed') })
  })

  .post(
    '/',
    async ({ body, set, status, t }) => {
      if (!!body.bounds === !!body.corridor) return status(400, { message: t('errors.tiles.packInvalid') })
      const result = await createRasterPack({
        shape: body.bounds
          ? { kind: 'bounds', bounds: body.bounds }
          : { kind: 'corridor', line: body.corridor!.polyline as [number, number][], bufferMetres: body.corridor!.bufferMetres },
        variant: body.variant,
        scale: body.scale ?? 2,
        format: body.format ?? 'webp',
        minZoom: body.minZoom,
        maxZoom: body.maxZoom,
      })
      switch (result.kind) {
        case 'created':
          return status(202, { packId: result.packId, tileCount: result.tileCount, estimatedBytes: result.estimatedBytes })
        case 'invalid':
          return status(400, { message: t('errors.tiles.packInvalid') })
        case 'too-large':
          return status(413, { message: t('errors.tiles.packTooLarge'), tileCount: result.tileCount, estimatedBytes: result.estimatedBytes })
        case 'full':
          set.headers['retry-after'] = '3600'
          return status(503, { message: t('errors.tiles.packStorageFull') })
        case 'busy':
          set.headers['retry-after'] = result.retryAfter
          return status(503, { message: t('errors.tiles.mapBusy') })
        case 'unavailable':
          set.headers['retry-after'] = '30'
          return status(503, { message: t('errors.tiles.mapUnavailable') })
      }
    },
    {
      body: createBody,
      beforeHandle: [createLimit],
      detail: {
        tags: ['Tiles'],
        summary: 'Make an offline map pack',
        description:
          'Queues a PMTiles archive of the watch map\'s raster tiles for an area (`bounds`) or along a route (`corridor`), never both. ' +
          'The server renders it at low priority behind live map requests; poll `GET /tiles/raster/packs/{packId}` every 10 s until `ready`, then download the file. ' +
          `${LIMITS} Requires a session; scoped API tokens get 403.`,
        responses: {
          202: jsonResponse(createdSchema, 'Queued, or already made'),
          400: jsonResponse(ErrorResponseSchema, 'Neither or both of `bounds` and `corridor`, a bad area or route, an unknown variant or scale, or a bad zoom range'),
          413: jsonResponse(tooLargeSchema, 'Over the tile or size cap; the counts say by how much'),
          ...errors,
        },
      },
    },
  )

  .get(
    '/:packId',
    async ({ params, set, status, t }) => {
      const result = await getRasterPack(params.packId)
      if (result.kind === 'not-found') return status(404, { message: t('errors.tiles.notAPack') })
      if (result.kind === 'unavailable') {
        set.headers['retry-after'] = '30'
        return status(503, { message: t('errors.tiles.mapUnavailable') })
      }
      set.headers['cache-control'] = 'private, no-cache'
      return result.pack
    },
    {
      params: t.Object({ packId: t.String() }),
      beforeHandle: [statusLimit],
      response: { 200: statusSchema, 404: ErrorResponseSchema, 503: ErrorResponseSchema },
      detail: {
        tags: ['Tiles'],
        summary: 'Offline map pack status',
        description:
          'How far a pack has rendered. Poll every 10 s while `queued` or `rendering`. A `failed` pack can be asked for again with the same request. ' +
          'Packs are kept 30 days after they were last made or downloaded. Limited to 600 requests in 10 minutes per session.',
        responses: {
          200: jsonResponse(statusSchema, 'The pack'),
          404: jsonResponse(ErrorResponseSchema, 'No such pack, or it expired'),
          ...errors,
        },
      },
    },
  )

  .get(
    '/:packId/file',
    async ({ params, request, session, set, status, t }) => {
      const release = downloads.acquire(session.id)
      if (!release) {
        set.headers['retry-after'] = '10'
        return status(429, { message: t('errors.rateLimit.exceeded') })
      }
      let result: Awaited<ReturnType<typeof getRasterPackFile>>
      try {
        result = await getRasterPackFile(params.packId, request.method === 'HEAD' ? 'HEAD' : 'GET', {
          range: request.headers.get('range') ?? undefined,
          ifRange: request.headers.get('if-range') ?? undefined,
        })
      } catch (err) {
        release()
        throw err
      }
      if (result.kind !== 'file') {
        release()
        if (result.kind === 'not-found') return status(404, { message: t('errors.tiles.notAPack') })
        set.headers['retry-after'] = '30'
        return status(503, { message: t('errors.tiles.mapUnavailable') })
      }
      return releaseWhenDone(result.response, release)
    },
    {
      params: t.Object({ packId: t.String() }),
      beforeHandle: [fileLimit],
      detail: {
        tags: ['Tiles'],
        summary: 'Download an offline map pack',
        description:
          'The ready pack as one PMTiles v3 archive: uncompressed directories, tiles in the format asked for, clustered. ' +
          'Supports `Range` (and `If-Range` with the `ETag`) so an interrupted download resumes; `Content-Length` is always sent. ' +
          'At most 2 downloads at once and 120 requests in 10 minutes per session.',
        responses: {
          200: { description: 'The whole archive', content: { 'application/vnd.pmtiles': { schema: { type: 'string', format: 'binary' } } } },
          206: { description: 'The bytes `Range` asked for, with `Content-Range`' },
          416: { description: 'A range past the end; `Content-Range` holds the size' },
          404: jsonResponse(ErrorResponseSchema, 'No such pack, or not ready yet'),
          ...errors,
        },
      },
    },
  )

export default app
