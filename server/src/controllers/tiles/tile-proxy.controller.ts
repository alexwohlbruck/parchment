/**
 * Tile proxy.
 *
 * Map tile sources are fetched by MapLibre itself, which can't attach our auth
 * header and is subject to the tile server's CORS policy. These routes send
 * those requests from the server instead, keeping provider keys server-side.
 * Ordinary data endpoints served by another service are not proxies and live
 * in their own module.
 */

import { Elysia } from 'elysia'
import { IntegrationId } from '../../types/integration.types'
import { permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import {
  isBridgeModelFile,
  isGoogle3dPath,
  isLandmarkModelFile,
  isObjectFlagFile,
  isObjectModelFile,
  isPortolanPath,
  isSourceName,
  isTileCoord,
  isTileSource,
} from '../../lib/tiles/tile-path'
import { badTileRequest } from '../../services/tiles/tile-proxy-response'
import {
  isEsriService,
  proxyEsriTile,
  proxyGoogle3dTile,
  proxyLoomTile,
  proxyTileRequest,
} from '../../services/tiles/provider-tile-proxy.service'
import {
  proxyBridgeIndex,
  proxyBridgeModel,
  proxyLandmarks,
  proxyMartinTile,
  proxyObjectFlags,
  proxyObjectModels,
} from '../../services/tiles/barrelman-tile-proxy.service'
import { proxyPortolanFile } from '../../services/tiles/portolan-tile-proxy.service'

const app = new Elysia({ prefix: '/proxy' })

const notFound = () => new Response('Not found', { status: 404 })

app.get(
  '/esri/:service/:z/:y/:x',
  async ({ params }) => {
    const { service, z, y, x } = params
    if (!isEsriService(service) || !isTileCoord(z, y, x)) return badTileRequest()
    return proxyEsriTile(params)
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy Esri basemap tiles',
      description: 'Raster tiles from ArcGIS Location Platform, with the Esri integration key attached server-side. `service` is `world-imagery`.',
    },
  },
)

// Its own instance, so the premium guard covers only these tiles.
const google3d = new Elysia().use(permissions(PermissionId.PREMIUM_PHOTOREALISTIC_3D)).get(
  '/google/3dtiles/*',
  async ({ params, request }) => {
    const path = params['*']
    if (!isGoogle3dPath(path)) return badTileRequest()
    return proxyGoogle3dTile(
      path,
      new URL(request.url).searchParams,
      request.headers.get('if-none-match'),
    )
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy Google Photorealistic 3D Tiles',
      description:
        'The root tileset and every tileset and glTF under it, with the Google Maps key attached server-side: the Google Maps system integration, else `GOOGLE_MAPS_API_KEY`. The `session` query is passed on unchanged. `Cache-Control`, `ETag`, `Expires` and `Last-Modified` are passed through, and `If-None-Match` is forwarded so an unchanged file answers 304. Requires the photorealistic 3D permission (403 without it). 501 when no Google Maps key is configured; 429 with `Retry-After` once the daily `google-3d-tiles` budget is spent.',
    },
  },
)
app.use(google3d)

app.get(
  '/loom/:service/geo/:z/:x/:y',
  async ({ params }) => {
    const { service, z, x, y } = params
    if (!isSourceName(service) || !isTileCoord(z, x, y)) return badTileRequest()
    return proxyLoomTile(params)
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy Loom tile service',
    },
  },
)

app.get(
  '/mapillary/:dataset/:version/:z/:x/:y',
  async ({ params }) => {
    const { dataset, version, z, x, y } = params
    if (!isSourceName(dataset, version) || !isTileCoord(z, x, y)) return badTileRequest()
    return proxyTileRequest(
      IntegrationId.MAPILLARY,
      (accessToken, { dataset, version, z, x, y }) =>
        `https://tiles.mapillary.com/maps/vtp/${dataset}/${version}/${z}/${x}/${y}?access_token=${encodeURIComponent(
          accessToken,
        )}`,
      params,
      'Mapillary',
    )
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy Mapillary vector tiles',
    },
  },
)

app.get(
  '/transitland/routes/:z/:x/:y',
  async ({ params }) => {
    if (!isTileCoord(params.z, params.x, params.y)) return badTileRequest()
    return proxyTileRequest(
      IntegrationId.TRANSITLAND,
      (apiKey, { z, x, y }) =>
        `https://transit.land/api/v2/tiles/routes/tiles/${z}/${x}/${y}.pbf?apikey=${encodeURIComponent(
          apiKey,
        )}`,
      params,
      'Transitland routes',
    )
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy Transitland route tiles',
    },
  },
)

app.get(
  '/transitland/stops/:z/:x/:y',
  async ({ params }) => {
    if (!isTileCoord(params.z, params.x, params.y)) return badTileRequest()
    return proxyTileRequest(
      IntegrationId.TRANSITLAND,
      (apiKey, { z, x, y }) =>
        `https://transit.land/api/v2/tiles/stops/tiles/${z}/${x}/${y}.pbf?apikey=${encodeURIComponent(
          apiKey,
        )}`,
      params,
      'Transitland stops',
    )
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy Transitland stop tiles',
    },
  },
)

// The landmark and bridge routes are declared before `/barrelman/:source/...`.
app.get(
  '/barrelman/landmarks/:z/:x/:y',
  ({ params: { z, x, y }, headers }) => {
    if (!isTileCoord(z, x, y)) return badTileRequest()
    return proxyLandmarks(`${z}/${x}/${y}`, headers['accept-encoding'])
  },
  { detail: { tags: ['Proxy'], summary: 'Proxy 3D landmark placement tiles' } },
)

app.get(
  '/barrelman/landmarks/models/:file',
  ({ params: { file }, headers }) => {
    if (!isLandmarkModelFile(file)) return notFound()
    return proxyLandmarks(`models/${file}`, headers['accept-encoding'])
  },
  { detail: { tags: ['Proxy'], summary: 'Proxy 3D landmark models' } },
)

app.get(
  '/barrelman/objects/models',
  ({ headers }) => proxyObjectModels(undefined, headers['accept-encoding']),
  { detail: { tags: ['Proxy'], summary: 'Proxy the name of the current object model pack' } },
)

app.get(
  '/barrelman/objects/models/:file',
  ({ params: { file }, headers }) => {
    if (!isObjectModelFile(file)) return notFound()
    return proxyObjectModels(file, headers['accept-encoding'])
  },
  { detail: { tags: ['Proxy'], summary: 'Proxy tree and street furniture models' } },
)

app.get(
  '/barrelman/objects/flags/:file',
  ({ params: { file }, headers }) => {
    if (!isObjectFlagFile(file)) return notFound()
    return proxyObjectFlags(file, headers['accept-encoding'])
  },
  { detail: { tags: ['Proxy'], summary: 'Proxy flag pictures', description: 'A flag by ISO 3166 code or Wikidata id, or `credits` for the artwork credits.' } },
)

app.get(
  '/barrelman/bridges/models/:file',
  async ({ params: { file }, headers }) => {
    if (!isBridgeModelFile(file)) return notFound()
    return proxyBridgeModel(file, headers['accept-encoding'])
  },
  { detail: { tags: ['Proxy'], summary: 'Proxy precomputed bridge meshes' } },
)

app.get(
  '/barrelman/bridges/index/:z/:x/:y',
  async ({ params, headers }) => {
    if (!isTileCoord(params.z, params.x, params.y)) return notFound()
    return proxyBridgeIndex(params, {
      ifNoneMatch: headers['if-none-match'],
      acceptEncoding: headers['accept-encoding'],
    })
  },
  { detail: { tags: ['Proxy'], summary: 'Proxy bridge deck mesh indexes', description: 'The precomputed deck meshes a zoom-14 tile meets, with their bounds, from Barrelman; revalidated by ETag.' } },
)

app.get(
  '/barrelman/:source/:z/:x/:y',
  async ({ params, query, headers }) => {
    const { source, z, x, y } = params
    if (!isTileSource(source) || !isTileCoord(z, x, y)) return badTileRequest()
    return proxyMartinTile(params, {
      decks: query.decks === '1',
      acceptEncoding: headers['accept-encoding'],
      ifNoneMatch: headers['if-none-match'],
    })
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy Barrelman tile requests',
    },
  },
)

app.get(
  '/portolan/*',
  async ({ params, query }) => {
    const rest = params['*']
    if (!isPortolanPath(rest)) return notFound()
    return proxyPortolanFile(rest, query.v)
  },
  {
    detail: {
      tags: ['Proxy'],
      summary: 'Proxy portolan transit tiles from Barrelman',
      description:
        'Optional `v` query: the merged pyramid version from its tiles.json, so a rebuild is not answered from the server cache.',
    },
  },
)

export default app
