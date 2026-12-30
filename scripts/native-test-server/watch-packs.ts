import { createHash } from 'node:crypto'
import { buildArchive, parseRange } from '../../render/src/pmtiles.ts'
import { planPack, type PackCover } from '../../server/src/lib/tiles/raster-pack'
import { MANIFEST, tileResponse } from './watch-tiles'

/**
 * 31l's offline packs over the numbered test tiles: planned with the server's own rules, "rendered" over a few
 * seconds so the watch shows progress, then served as one PMTiles archive with `Range`.
 */
interface Pack {
  id: string
  cover: PackCover
  variant: string
  scale: number
  tileCount: number
  startedAt: number
  file?: Uint8Array
}

const packs = new Map<string, Pack>()
const RENDER_MS = 3_000
export const PACK_PATH = /^\/tiles\/raster\/packs(?:\/([0-9a-f]{32})(\/file)?)?$/

export async function packResponse(req: Request, path: string): Promise<Response> {
  const m = PACK_PATH.exec(path)!
  const [, id, file] = m
  if (!id) return req.method === 'POST' ? create(await req.json().catch(() => null)) : new Response('not found', { status: 404 })
  const pack = packs.get(id)
  if (!pack) return Response.json({ message: "That offline map doesn't exist or isn't ready" }, { status: 404 })
  const progress = Math.min(1, (Date.now() - pack.startedAt) / RENDER_MS)
  if (!file) {
    return Response.json({ status: progress < 1 ? 'rendering' : 'ready', progress, bytes: progress < 1 ? null : (await archive(pack)).length, version: MANIFEST.version })
  }
  if (progress < 1) return Response.json({ message: 'Not ready' }, { status: 404 })
  const bytes = await archive(pack)
  const etag = `"${id.slice(0, 20)}-${bytes.length}"`
  const ifRange = req.headers.get('if-range')
  const range = !ifRange || ifRange === etag ? parseRange(req.headers.get('range') ?? undefined, bytes.length) : null
  const { start, end } = range ?? { start: 0, end: bytes.length - 1 }
  return new Response(req.method === 'HEAD' ? null : bytes.slice(start, end + 1), {
    status: range ? 206 : 200,
    headers: {
      'content-type': 'application/vnd.pmtiles',
      'content-length': String(end - start + 1),
      'accept-ranges': 'bytes',
      etag,
      ...(range ? { 'content-range': `bytes ${start}-${end}/${bytes.length}` } : {}),
    },
  })
}

function create(body: any): Response {
  if (!body || !!body.bounds === !!body.corridor || !MANIFEST.variants.includes(body.variant)) {
    return Response.json({ message: "That area or route can't be saved" }, { status: 400 })
  }
  const plan = planPack({
    shape: body.bounds ? { kind: 'bounds', bounds: body.bounds } : { kind: 'corridor', line: body.corridor.polyline, bufferMetres: body.corridor.bufferMetres },
    scale: body.scale ?? 2,
    format: 'png',
    minZoom: body.minZoom,
    maxZoom: body.maxZoom,
  })
  if (!plan.ok) {
    return Response.json({ message: plan.reason, tileCount: plan.tileCount, estimatedBytes: plan.estimatedBytes }, { status: plan.reason === 'tooLarge' ? 413 : 400 })
  }
  const id = createHash('sha256').update(JSON.stringify([body.variant, body.scale ?? 2, plan.cover])).digest('hex').slice(0, 32)
  if (!packs.has(id)) packs.set(id, { id, cover: plan.cover, variant: body.variant, scale: body.scale ?? 2, tileCount: plan.tileCount, startedAt: Date.now() })
  return Response.json({ packId: id, tileCount: plan.tileCount, estimatedBytes: plan.estimatedBytes }, { status: 202 })
}

async function archive(pack: Pack): Promise<Uint8Array> {
  if (pack.file) return pack.file
  const tiles: { z: number; x: number; y: number; data: Uint8Array }[] = []
  for (const { z, rows } of pack.cover) {
    for (const [y, x0, x1] of rows) {
      for (let x = x0; x <= x1; x++) {
        const data = new Uint8Array(await tileResponse(`/tiles/raster/${MANIFEST.version}/${pack.variant}/${pack.scale}/${z}/${x}/${y}.png`).arrayBuffer())
        tiles.push({ z, x, y, data })
      }
    }
  }
  const layout = buildArchive(tiles.map(({ z, x, y, data }) => ({ z, x, y, length: data.length })), 'png')
  const out = new Uint8Array(layout.bytes)
  out.set(layout.prefix)
  const byKey = new Map(tiles.map((t) => [`${t.z}/${t.x}/${t.y}`, t.data]))
  for (const t of layout.tiles) out.set(byKey.get(`${t.z}/${t.x}/${t.y}`)!, t.offset)
  pack.file = out
  return out
}
