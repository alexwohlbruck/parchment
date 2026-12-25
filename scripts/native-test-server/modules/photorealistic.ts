import { PermissionId } from '../../../server/src/types/auth.types'
import { isGoogle3dPath } from '../../../server/src/lib/tiles/tile-path'
import { get, post, type Context, type Route } from '../router'
import { revokedPermissions } from '../account'

/**
 * `/proxy/google/3dtiles/*`, as the server answers it. With a Google key it
 * proxies Google's tiles; without one it serves the MapLibre fork's Charlotte
 * fixture in the shape Google's tilesets have, so the apps run the same path.
 */

const FIXTURE = new URL('../assets/3dtiles/charlotte/', import.meta.url)
const FIXTURE_DATASET = 'charlotte'
const FIXTURE_SESSION = 'fixture-session'
const GOOGLE_HEADERS = ['content-type', 'cache-control', 'etag', 'expires', 'last-modified']

interface State {
  /** Answer every tile with this status instead, to check how the apps stop. */
  status: 200 | 403 | 429 | 501
  googleKey: string | null
  /** Root tilesets fetched from Google; each starts a billed session. */
  googleRoots: number
  googleRootLimit: number
  requests: number
}

const state: State = { status: 200, googleKey: null, googleRoots: 0, googleRootLimit: 3, requests: 0 }

export function configurePhotorealistic(options: { googleKey?: string | null; googleRootLimit?: number }) {
  state.googleKey = options.googleKey?.trim() || null
  if (options.googleRootLimit !== undefined) state.googleRootLimit = options.googleRootLimit
}

const googlePath = (dataset: string, file: string) => `/v1/3dtiles/datasets/${dataset}/files/${file}`

/** Google names children by absolute path and puts the session only on the root's links. */
async function fixtureFile(path: string): Promise<Response | null> {
  if (path === 'root.json') {
    const tileset = await Bun.file(new URL('tileset.json', FIXTURE)).json()
    const visit = (tile: any) => {
      if (tile.content?.uri) tile.content.uri = `${googlePath(FIXTURE_DATASET, tile.content.uri)}?session=${FIXTURE_SESSION}`
      tile.children?.forEach(visit)
    }
    visit(tileset.root)
    return Response.json(tileset)
  }
  const file = path.match(new RegExp(`^datasets/${FIXTURE_DATASET}/files/([\\w.-]+)$`))?.[1]
  if (!file) return null
  const body = Bun.file(new URL(file, FIXTURE))
  if (!(await body.exists())) return null
  if (file.endsWith('.json')) {
    const tileset = await body.json()
    const visit = (tile: any) => {
      if (tile.content?.uri) tile.content.uri = googlePath(FIXTURE_DATASET, tile.content.uri)
      tile.children?.forEach(visit)
    }
    visit(tileset.root)
    return Response.json(tileset)
  }
  return new Response(body, { headers: { 'content-type': 'model/gltf-binary' } })
}

const etagOf = async (res: Response) => {
  const bytes = new Uint8Array(await res.clone().arrayBuffer())
  return `"${Bun.hash(bytes).toString(16)}"`
}

async function serveFixture(ctx: Context, path: string): Promise<Response> {
  if (path !== 'root.json' && ctx.query.get('session') !== FIXTURE_SESSION) {
    return new Response('Missing session', { status: 400 })
  }
  const res = await fixtureFile(path)
  if (!res) return new Response('Not found', { status: 404 })
  const etag = await etagOf(res)
  const headers = { etag, 'cache-control': 'private, max-age=3600' }
  if (ctx.req.headers.get('if-none-match') === etag) return new Response(null, { status: 304, headers })
  res.headers.set('etag', etag)
  res.headers.set('cache-control', headers['cache-control'])
  return res
}

async function proxyGoogle(ctx: Context, path: string, key: string): Promise<Response> {
  if (path === 'root.json') {
    if (state.googleRoots >= state.googleRootLimit) {
      return new Response('Root session limit for this run', { status: 429 })
    }
    state.googleRoots++
  }
  const query = new URLSearchParams(ctx.query)
  query.set('key', key)
  const ifNoneMatch = ctx.req.headers.get('if-none-match')
  const upstream = await fetch(`https://tile.googleapis.com/v1/3dtiles/${path}?${query}`, {
    headers: ifNoneMatch ? { 'If-None-Match': ifNoneMatch } : undefined,
  })
  const headers = new Headers()
  for (const name of GOOGLE_HEADERS) {
    const value = upstream.headers.get(name)
    if (value) headers.set(name, value)
  }
  return new Response(upstream.body, { status: upstream.status, headers })
}

export async function google3dTile(ctx: Context): Promise<Response> {
  state.requests++
  const path = ctx.params['*']
  if (!ctx.req.headers.get('authorization')?.startsWith('Bearer ')) return new Response('Unauthorized', { status: 401 })
  if (revokedPermissions.has(PermissionId.PREMIUM_PHOTOREALISTIC_3D)) return new Response('Forbidden', { status: 403 })
  if (state.status !== 200) return new Response(`Test status ${state.status}`, { status: state.status })
  if (!isGoogle3dPath(path)) return new Response('Invalid tile request', { status: 400 })
  return state.googleKey ? proxyGoogle(ctx, path, state.googleKey) : serveFixture(ctx, path)
}

const report = () => ({
  source: state.googleKey ? 'google' : 'fixture',
  status: state.status,
  permission: !revokedPermissions.has(PermissionId.PREMIUM_PHOTOREALISTIC_3D),
  requests: state.requests,
  googleRoots: state.googleRoots,
  googleRootLimit: state.googleRootLimit,
})

/** `{status?, permission?, reset?}`: switch how the tiles answer while an app runs. */
function control({ body }: Context) {
  const { status, permission, reset } = (body ?? {}) as { status?: State['status']; permission?: boolean; reset?: boolean }
  if (status !== undefined) state.status = status
  if (permission === false) revokedPermissions.add(PermissionId.PREMIUM_PHOTOREALISTIC_3D)
  if (permission === true) revokedPermissions.delete(PermissionId.PREMIUM_PHOTOREALISTIC_3D)
  if (reset) state.requests = 0
  return report()
}

export const routes: Route[] = [
  get('/proxy/google/3dtiles/*', google3dTile),
  get('/__test/photorealistic', report),
  post('/__test/photorealistic', control),
]
