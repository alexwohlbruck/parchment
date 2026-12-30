/** The watch map's server-rendered raster tiles (spec 31i). */
export const RASTER_MIN_ZOOM = 0
export const RASTER_MAX_ZOOM = 18
export const RASTER_SCALES = [1, 2] as const
export const RASTER_TILE_SIZE = 256
export const RASTER_TEMPLATE = '/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.webp'

export type RasterFormat = 'webp' | 'png'

const OSM_CREDIT = '© OpenStreetMap contributors'
const STYLE_CREDIT = '© MapTiler'
const TERRAIN_CREDIT = '© Mapterhorn'

const hasOutdoors = (variants: readonly string[]) => variants.some(v => v.startsWith('outdoors-'))

/** The outdoors variants draw contours and relief from Mapterhorn's terrain, which is credited with them. */
export function rasterAttribution(variants: readonly string[]): string {
  return hasOutdoors(variants) ? `${OSM_CREDIT}, ${TERRAIN_CREDIT}` : OSM_CREDIT
}

/** Every credit the watch lists behind its info button: OpenStreetMap's data, MapTiler's cartography, and the terrain. */
export function rasterCredits(variants: readonly string[]): string[] {
  return hasOutdoors(variants) ? [OSM_CREDIT, STYLE_CREDIT, TERRAIN_CREDIT] : [OSM_CREDIT, STYLE_CREDIT]
}

export interface RasterTile {
  version: string
  variant: string
  scale: number
  z: number
  x: number
  y: number
  format: RasterFormat
}

const VERSION_RE = /^[\w.-]{1,40}$/
const VARIANT_RE = /^[a-z0-9-]{1,32}$/
const INT_RE = /^\d{1,7}$/
const FILE_RE = /^(\d{1,7})\.(webp|png)$/

/** The tile a path names, or null when any part is malformed or off the map. */
export function parseRasterTile(params: { version: string; variant: string; scale: string; z: string; x: string; file: string }): RasterTile | null {
  const file = FILE_RE.exec(params.file)
  if (!file || !VERSION_RE.test(params.version) || !VARIANT_RE.test(params.variant)) return null
  if (![params.scale, params.z, params.x].every((v) => INT_RE.test(v))) return null
  const [scale, z, x, y] = [params.scale, params.z, params.x, file[1]].map(Number)
  if (!(RASTER_SCALES as readonly number[]).includes(scale)) return null
  if (z < RASTER_MIN_ZOOM || z > RASTER_MAX_ZOOM || x >= 2 ** z || y >= 2 ** z) return null
  return { version: params.version, variant: params.variant, scale, z, x, y, format: file[2] as RasterFormat }
}

/** WebP unless the path asks for PNG or the client says it can't read WebP. */
export function negotiateRasterFormat(requested: RasterFormat, accept: string | null | undefined): RasterFormat {
  if (requested === 'png' || !accept) return requested
  return /image\/webp|image\/\*|\*\/\*/.test(accept) ? 'webp' : 'png'
}

export function rasterTilePath(tile: Omit<RasterTile, 'format'>, format: RasterFormat): string {
  return `/tiles/raster/${tile.version}/${tile.variant}/${tile.scale}/${tile.z}/${tile.x}/${tile.y}.${format}`
}
