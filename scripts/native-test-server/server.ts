import { find, PASS, type Context } from './router'
import { routes } from './routes'
import { isPublicRead, proxy } from './upstream'
import { PACK_PATH, packResponse } from './watch-packs'
import { MANIFEST, TILE_PATH, renderedResponse, tileResponse } from './watch-tiles'

export interface Options {
  /** Answer public reads from fixtures only, with no upstream requests. */
  offline?: boolean
  /** A `parchment-render` origin to draw the watch map from, instead of the numbered test tiles. */
  raster?: string
  log?: (line: string) => void
  /** Every write no route claims, with its body, for checking what an app sent. */
  onWrite?: (method: string, path: string, body: unknown) => void
}

const ASSETS = new URL('./assets/', import.meta.url)

async function readBody(req: Request): Promise<unknown> {
  if (req.method === 'GET' || req.method === 'HEAD') return undefined
  const text = await req.text().catch(() => '')
  if (!text) return undefined
  try {
    return JSON.parse(text)
  } catch {
    return text
  }
}

function toResponse(result: unknown): Response {
  if (result instanceof Response) return result
  if (result === undefined || result === null) return new Response(null, { status: 204 })
  return Response.json(result)
}

/** A write no route claims: plausible success, kept on this machine. */
function acceptWrite(method: string, body: unknown): Response {
  if (method === 'DELETE') return new Response(null, { status: 204 })
  const now = new Date().toISOString()
  const echo = body && typeof body === 'object' && !Array.isArray(body) ? body : {}
  return Response.json({ id: crypto.randomUUID(), ...echo, success: true, createdAt: now, updatedAt: now })
}

export async function handle(req: Request, options: Options = {}): Promise<Response> {
  const url = new URL(req.url)
  const path = url.pathname.replace(/\/+$/, '') || '/'
  const method = req.method === 'HEAD' ? 'GET' : req.method
  const log = (source: string, res: Response) => options.log?.(`${req.method} ${url.pathname}${url.search} → ${res.status} ${source}`)

  if (path.startsWith('/assets/')) {
    const file = Bun.file(new URL(path.slice('/assets/'.length), ASSETS))
    const res = (await file.exists()) ? new Response(file) : new Response('not found', { status: 404 })
    log('asset', res)
    return res
  }
  if (options.raster && (path === '/tiles/raster/manifest' || TILE_PATH.test(path))) {
    const res = await renderedResponse(path, req.headers.get('accept'), options.raster)
    log('parchment-render', res)
    return res
  }
  if (path === '/tiles/raster/manifest' || path === '/manifest.json') {
    const res = Response.json(MANIFEST)
    log('watch-tiles', res)
    return res
  }
  if (TILE_PATH.test(path)) return tileResponse(path)
  if (PACK_PATH.test(path)) {
    const res = await packResponse(req, path)
    log('watch-packs', res)
    return res
  }

  const body = await readBody(req)
  const hit = find(routes, method, path)
  if (hit) {
    const ctx: Context = {
      req,
      url,
      params: hit.params,
      query: url.searchParams,
      body,
      origin: url.origin,
    }
    try {
      const result = await hit.route.handler(ctx)
      if (result !== PASS) {
        const res = toResponse(result)
        log('fixture', res)
        return res
      }
    } catch (error) {
      const res = Response.json({ message: String(error) }, { status: 500 })
      log(`error ${error}`, res)
      return res
    }
  }
  if (method !== 'GET') {
    options.onWrite?.(method, path, body)
    const res = acceptWrite(method, body)
    log('accepted write', res)
    return res
  }
  if (!options.offline && isPublicRead(req.method, path)) {
    const res = await proxy(req, url)
    log('upstream', res)
    return res
  }
  const res = Response.json({ message: 'Not in the native test server' }, { status: 404 })
  log('UNHANDLED', res)
  return res
}
