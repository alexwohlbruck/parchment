import { Elysia, t } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { bySession, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import { InflightLimiter } from '../../lib/http/inflight-limiter'
import { negotiateRasterFormat, parseRasterTile } from '../../lib/tiles/raster-tile'
import { getRasterManifest, getRasterTile } from '../../services/tiles/raster-tile.service'
import { ErrorResponseSchema, jsonResponse } from '../../types/api-response.types'

const TEN_MINUTES = 10 * 60_000
const DAY = 24 * 60 * 60_000
const tenMinuteLimit = rateLimitHandler({ name: 'raster-tiles-10m', limit: 1_200, windowMs: TEN_MINUTES }, bySession)
const dailyLimit = rateLimitHandler({ name: 'raster-tiles-day', limit: 25_000, windowMs: DAY }, bySession)
const renders = new InflightLimiter(64)
const TILE_CACHE_CONTROL = 'private, max-age=2592000, immutable'

const manifestSchema = t.Object({
  version: t.String({ description: 'The watch styles and map data this tile set was drawn from. Part of every tile path.' }),
  variants: t.Array(t.String(), { description: 'The standard map, `watch-light` and `watch-dark`, and the topographic map, `outdoors-light` and `outdoors-dark`, with `-ft` copies labelling heights in feet.' }),
  tileSize: t.Number({ description: 'Points per tile side.' }),
  scales: t.Array(t.Number(), { description: 'Pixels per point the server renders: 1 or 2.' }),
  minZoom: t.Number(),
  maxZoom: t.Number(),
  template: t.String({ description: 'Tile path with `{version}`, `{variant}`, `{scale}`, `{z}`, `{x}` and `{y}`.' }),
  background: t.Record(t.String(), t.String(), { description: 'Hex colour per variant, drawn where no tile has loaded yet.' }),
  attribution: t.String({ description: 'The OpenStreetMap credit alone, for older watch apps.' }),
  credits: t.Array(t.String(), { description: 'Every credit the tiles need, one entry each.' }),
})

const errors = {
  401: jsonResponse(ErrorResponseSchema, 'No session'),
  403: jsonResponse(ErrorResponseSchema, 'A scoped API token; tiles need a full session'),
  503: jsonResponse(ErrorResponseSchema, 'The renderer is busy or down; retry after `Retry-After` seconds'),
}

const app = new Elysia({ prefix: '/tiles/raster' })
  .use(i18nPlugin)
  .use(requireAuth)
  .onBeforeHandle(({ scopes, status, t }) => {
    if (scopes) return status(403, { message: t('errors.auth.tokenNotAllowed') })
  })

  .get(
    '/manifest',
    async ({ status, set, t }) => {
      const manifest = await getRasterManifest()
      if (!manifest) {
        set.headers['retry-after'] = '30'
        return status(503, { message: t('errors.tiles.mapUnavailable') })
      }
      set.headers['cache-control'] = 'private, no-cache'
      return manifest
    },
    {
      response: { 200: manifestSchema, 503: ErrorResponseSchema },
      detail: {
        tags: ['Tiles'],
        summary: 'Watch map tile manifest',
        description:
          'The current version, variants, zoom range, URL template and credit for the server-rendered raster map used by the watch apps. ' +
          'Requires a session (phone, web or a watch\'s companion session); scoped API tokens get 403. Not cached: read it when the map opens.',
        responses: { 200: jsonResponse(manifestSchema, 'The current manifest'), ...errors },
      },
    },
  )

  .get(
    '/:version/:variant/:scale/:z/:x/:file',
    async ({ params, headers, session, set, status, t }) => {
      const tile = parseRasterTile(params)
      if (!tile) return status(404, { message: t('errors.tiles.notATile') })

      const release = renders.acquire(session.id)
      if (!release) {
        set.headers['retry-after'] = '1'
        return status(429, { message: t('errors.rateLimit.exceeded') })
      }
      try {
        const result = await getRasterTile(tile, negotiateRasterFormat(tile.format, headers.accept), headers['if-none-match'])
        switch (result.kind) {
          case 'tile':
            return new Response(result.data, {
              headers: {
                'Content-Type': result.contentType,
                'Cache-Control': TILE_CACHE_CONTROL,
                ETag: result.etag,
                Vary: 'Accept',
                ...(result.cache ? { 'X-Cache': result.cache } : {}),
              },
            })
          case 'not-modified':
            return new Response(null, { status: 304, headers: { 'Cache-Control': TILE_CACHE_CONTROL, ETag: result.etag, Vary: 'Accept' } })
          case 'moved':
            return new Response(null, { status: 301, headers: { Location: result.location, 'Cache-Control': 'private, max-age=60' } })
          case 'not-found':
            return status(404, { message: t('errors.tiles.notATile') })
          case 'busy':
            set.headers['retry-after'] = result.retryAfter
            return status(503, { message: t('errors.tiles.mapBusy') })
          case 'unavailable':
            set.headers['retry-after'] = '2'
            return status(503, { message: t('errors.tiles.mapUnavailable') })
        }
      } finally {
        release()
      }
    },
    {
      params: t.Object({
        version: t.String({ description: 'The manifest\'s `version`. Any other answers 301 to the current one.' }),
        variant: t.String({ description: 'A manifest variant, such as `watch-light` or `outdoors-dark-ft`.' }),
        scale: t.String({ description: '`1` (256 px) or `2` (512 px).' }),
        z: t.String({ description: 'Zoom, 0–18.' }),
        x: t.String(),
        file: t.String({ description: '`{y}.webp`, or `{y}.png` for PNG.' }),
      }),
      detail: {
        tags: ['Tiles'],
        summary: 'Watch map raster tile',
        description:
          'A 256-point raster tile of Parchment\'s map style, rendered by the server at 1× or 2×. Immutable per version; send `If-None-Match`. Requires a session. 429 and 503 carry `Retry-After`.\n\n' +
          'WebP (quality 90), or PNG when the path ends in `.png` or `Accept` lacks `image/webp`. ' +
          'Limited per session to 1,200 tiles in 10 minutes and 25,000 a day, with at most 64 in flight.',
        responses: {
          200: { description: 'The tile', content: { 'image/webp': { schema: { type: 'string', format: 'binary' } }, 'image/png': { schema: { type: 'string', format: 'binary' } } } },
          301: { description: 'An old version: `Location` is the same tile under the current one' },
          304: { description: 'The tile matches `If-None-Match`' },
          ...errors,
          404: jsonResponse(ErrorResponseSchema, 'A malformed path, an unknown variant, or a tile off the map'),
          429: jsonResponse(ErrorResponseSchema, 'Over the session\'s tile budget or in-flight cap; retry after `Retry-After` seconds'),
        },
      },
      beforeHandle: [tenMinuteLimit, dailyLimit],
    },
  )

export default app
