import type { SourceSpecification, StyleSpecification } from 'maplibre-gl'
import { MAP_STYLE_IDS, type MapStyleId, type PoiStyleId } from '@/types/map.types'
import { POI_STYLES } from './build'
import { GLOBE_PROTOCOL } from './globe-layers'
import type { FlavorId } from './tokens'

/** Stands for `<server>/proxy/barrelman`; the native app substitutes it per server. */
export const TILES_PLACEHOLDER = '{{tiles}}'
/** Stands for the web origin. */
export const ASSETS_PLACEHOLDER = '{{assets}}'
/** Where the export is served from, under the web origin. */
export const STYLE_EXPORT_PATH = '/styles/v1'

export const FLAVORS: FlavorId[] = ['light', 'dark']

export interface StyleVariant {
  key: string
  mapStyle: MapStyleId
  flavor: FlavorId
  poiStyle: PoiStyleId
  hdRoads: boolean
}

export function variantKey({ mapStyle, flavor, poiStyle, hdRoads }: Omit<StyleVariant, 'key'>): string {
  return `${mapStyle}-${flavor}-${poiStyle}-${hdRoads ? 'hd' : 'sd'}`
}

/** One sprite serves every variant of a map style and flavor. */
export function spriteKey({ mapStyle, flavor }: Pick<StyleVariant, 'mapStyle' | 'flavor'>): string {
  return `${mapStyle}-${flavor}`
}

export function styleVariants(): StyleVariant[] {
  return MAP_STYLE_IDS.flatMap(mapStyle =>
    FLAVORS.flatMap(flavor =>
      POI_STYLES.flatMap(poiStyle =>
        [true, false].map(hdRoads => ({ key: variantKey({ mapStyle, flavor, poiStyle, hdRoads }), mapStyle, flavor, poiStyle, hdRoads })),
      ),
    ),
  )
}

/** A tile server or web-origin URL, with its origin swapped for a placeholder. */
export function placeholderUrl(url: string, tileServerUrl: string): string {
  if (url.startsWith(tileServerUrl)) return TILES_PLACEHOLDER + url.slice(tileServerUrl.length)
  if (url.startsWith('/')) return ASSETS_PLACEHOLDER + url
  if (/^https?:\/\//.test(url)) return url
  throw new Error(`No placeholder for ${url}`)
}

function placeholderSource(source: SourceSpecification, tileServerUrl: string, globeFile: string): SourceSpecification {
  const tiles = 'tiles' in source ? source.tiles : undefined
  if (tiles?.some(url => url.startsWith(`${GLOBE_PROTOCOL}://`))) {
    const { tiles: _, ...rest } = source as SourceSpecification & { tiles: string[] }
    return { ...rest, url: `pmtiles://${ASSETS_PLACEHOLDER}${STYLE_EXPORT_PATH}/${globeFile}` } as SourceSpecification
  }
  const url = 'url' in source && typeof source.url === 'string' ? placeholderUrl(source.url, tileServerUrl) : undefined
  return {
    ...source,
    ...(tiles ? { tiles: tiles.map(t => placeholderUrl(t, tileServerUrl)) } : {}),
    ...(url ? { url } : {}),
  } as SourceSpecification
}

/**
 * The style with every origin-specific URL swapped for a placeholder, pointed
 * at the baked sprite and the packed globe tiles.
 *
 * `sprite` is the sprite's base name in the export, without `@2x` or extension.
 */
export function withPlaceholders(
  style: StyleSpecification,
  { tileServerUrl, sprite, globeFile }: { tileServerUrl: string; sprite: string; globeFile: string },
): StyleSpecification {
  return {
    ...style,
    ...(style.glyphs ? { glyphs: placeholderUrl(style.glyphs, tileServerUrl) } : {}),
    sprite: `${ASSETS_PLACEHOLDER}${STYLE_EXPORT_PATH}/${sprite}`,
    sources: Object.fromEntries(
      Object.entries(style.sources).map(([id, source]) => [id, placeholderSource(source, tileServerUrl, globeFile)]),
    ),
  }
}
