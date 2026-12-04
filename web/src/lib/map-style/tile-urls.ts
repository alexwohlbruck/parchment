import { withElevationFormat } from '@/lib/map-elevation/elevated-lines'
import { basemapMaxzoom } from '@/lib/map-style/basemap-zoom'
import { DETAIL_TILES } from '@/lib/map-style/detail-layers'
import { withFixtures } from '@/lib/map-style/fixture-layers'
import { withCampus } from '@/lib/map-style/campus-labels'

/**
 * Bump only when the app starts reading a tile field older cached tiles lack.
 * Every bump empties the CDN, browser and offline tile caches for every user.
 */
const TILE_FORMAT = 1

/**
 * OpenStreetMap for the data, MapTiler for the cartography: the layer spec is
 * derived from their Streets v2, and the glyph-only POI treatment from their
 * Streets v4. Both are credited whichever POI style is showing.
 */
const OSM_ATTRIBUTION =
  '<a href="https://www.openstreetmap.org/copyright" target="_blank">&copy; OpenStreetMap</a> ' +
  '<a href="https://www.maptiler.com/copyright/" target="_blank">&copy; MapTiler</a>'

/** A detail tile url asking for the deck pieces drawn over the tile, or not. */
export function withDeckPieces(url: string, on: boolean): string {
  const plain = url.replace(/&decks=1(?=&|$)/, '')
  return on ? `${plain}&decks=1` : plain
}

export function buildTileUrl(tileServerUrl: string, source = 'basemap'): string {
  return `${tileServerUrl}/${source}/{z}/{x}/{y}?v=${TILE_FORMAT}`
}

export function detailTileUrl(tileServerUrl: string, source: string, decks: boolean): string {
  const url = buildTileUrl(tileServerUrl, source)
  return source === DETAIL_TILES ? withDeckPieces(withCampus(withFixtures(withElevationFormat(url))), decks) : url
}

export function origin(): string {
  return typeof window !== 'undefined' ? window.location.origin : ''
}

export function vectorSource(tileServerUrl: string) {
  return {
    type: 'vector' as const,
    tiles: [buildTileUrl(tileServerUrl)],
    maxzoom: basemapMaxzoom(),
    attribution: OSM_ATTRIBUTION,
  }
}
