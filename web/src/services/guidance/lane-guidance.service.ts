import type { Map as MaplibreMap } from 'maplibre-gl'
import type { LngLat } from '@/types/map.types'
import type { RoadGlyph } from '@/lib/guidance/lanes'
import { tileRange } from '@/lib/offline/tile-math'
import { savedForRessel } from '@/services/offline/saved-tile.service'
import { DETAIL_SOURCE } from '@/lib/map-style/detail-layers'
import { ROAD_GLYPH_TILES } from '@/lib/map-style/road-markings'

const SEARCH_DEGREES = 0.0015

/** Turn arrows from the detail tiles already loaded around `at`. */
export function roadGlyphsNear(map: MaplibreMap, at: LngLat): RoadGlyph[] {
  let features: GeoJSON.Feature[] = []
  try {
    features = map.querySourceFeatures(DETAIL_SOURCE, { sourceLayer: ROAD_GLYPH_TILES })
  } catch {
    return []
  }
  return arrowsNear(features, at)
}

function arrowsNear(features: GeoJSON.Feature[], at: LngLat): RoadGlyph[] {
  const glyphs: RoadGlyph[] = []
  for (const f of features) {
    if (f.geometry.type !== 'Point') continue
    const [lng, lat] = f.geometry.coordinates
    if (Math.abs(lat - at.lat) > SEARCH_DEGREES || Math.abs(lng - at.lng) > SEARCH_DEGREES * 1.5) continue
    const glyph = f.properties?.glyph
    if (typeof glyph !== 'string' || !glyph.startsWith('road-arrow')) continue
    glyphs.push({ glyph, direction: Number(f.properties?.direction ?? 0), position: { lat, lng } })
  }
  return glyphs
}

const GLYPH_ZOOM = 16

/** The same for an engine whose detail tiles can't be read: asks for the few small tiles around `at`. Null when one didn't come. */
export async function fetchRoadGlyphs(tileRoot: string, at: LngLat): Promise<RoadGlyph[] | null> {
  const [{ VectorTile }, { default: Pbf }] = await Promise.all([import('@mapbox/vector-tile'), import('pbf')])
  const reach = [SEARCH_DEGREES * 1.5, SEARCH_DEGREES]
  const range = tileRange([at.lng - reach[0], at.lat - reach[1], at.lng + reach[0], at.lat + reach[1]], GLYPH_ZOOM)
  const tiles: Promise<GeoJSON.Feature[]>[] = []
  for (let x = range.minX; x <= range.maxX; x++) {
    for (let y = range.minY; y <= range.maxY; y++) tiles.push(glyphTile(x, y))
  }

  async function glyphTile(x: number, y: number): Promise<GeoJSON.Feature[]> {
    const url = `${tileRoot}/${ROAD_GLYPH_TILES}/${GLYPH_ZOOM}/${x}/${y}`
    const response = await fetch(url, { credentials: 'omit' }).catch(async error => {
      const saved = await savedForRessel(tileRoot, url)
      if (!saved) throw error
      return saved
    })
    if (response.status === 204 || response.status === 404) return []
    if (!response.ok) throw new Error(`Road glyph tile: ${response.status}`)
    const layer = new VectorTile(new Pbf(await response.arrayBuffer())).layers[ROAD_GLYPH_TILES]
    return Array.from({ length: layer?.length ?? 0 }, (_, i) => layer.feature(i).toGeoJSON(x, y, GLYPH_ZOOM))
  }

  try {
    return arrowsNear((await Promise.all(tiles)).flat(), at)
  } catch {
    return null
  }
}
