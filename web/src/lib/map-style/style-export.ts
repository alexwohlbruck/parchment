import type { SourceSpecification, StyleSpecification } from 'maplibre-gl'
import { MAP_STYLE_IDS, ShadowMode, type Basemap, type MapStyleId, type PoiStyleId } from '@/types/map.types'
import { POI_STYLES } from './build'
import { GLOBE_PROTOCOL } from './globe-layers'
import type { PlaceCategoryDefinition } from '@server/lib/category/category-palette'
import { MARKER_BADGE_RING_WIDTH, MARKER_GLYPH_RATIO, MARKER_PLATE_SIZE } from '@/lib/map-marker/marker-metrics.mjs'
import { LIFT_BLUR, LIFT_DROP } from './poi-badge'
import { poiBadgeColors, type FlavorId, type PoiBadgeColors } from './tokens'
import { themeShading } from './themes'
import { LIGHT_INTENSITY, flavorShading } from '@/lib/map/lighting/building-shade'
import { FACADE_FLAVOR } from '@/lib/map/lighting/facade-shader'
import { shadowModeShading } from '@/lib/map/lighting/shadow-mode'
import { LANDMARK_SOURCE, LANDMARK_TILES } from './detail-layers'
import { MIDSUMMER } from '@/lib/map-objects/seasons'
import type { LandmarkSurfaces } from '@/lib/map-objects/landmarks/landmarks'
import { seasonalLandmarkFlavor } from '@/lib/map-objects/landmarks/landmark-flavor'

/** Stands for `<server>/proxy/barrelman`; the native app substitutes it per server. */
export const TILES_PLACEHOLDER = '{{tiles}}'
/** Stands for the web origin. */
export const ASSETS_PLACEHOLDER = '{{assets}}'
/** Where the export is served from, under the web origin. */
export const STYLE_EXPORT_PATH = '/styles/v1'

export const FLAVORS: FlavorId[] = ['light', 'dark']

export interface StyleVariant {
  key: string
  basemap: Basemap
  mapStyle: MapStyleId
  /** The flavor its labels and sprite are drawn in: always dark on hybrid, light on aerial. */
  flavor: FlavorId
  /** Absent on aerial, which draws no POIs or roads. */
  poiStyle?: PoiStyleId
  hdRoads?: boolean
}

export function variantKey({ basemap, mapStyle, flavor, poiStyle, hdRoads }: Omit<StyleVariant, 'key'>): string {
  if (basemap === 'satellite') return `${mapStyle}-aerial`
  return `${mapStyle}-${basemap === 'hybrid' ? 'hybrid' : flavor}-${poiStyle}-${hdRoads ? 'hd' : 'sd'}`
}

/** One sprite serves every variant of a map style and flavor. */
export function spriteKey({ mapStyle, flavor }: Pick<StyleVariant, 'mapStyle' | 'flavor'>): string {
  return `${mapStyle}-${flavor}`
}

const withKey = (variant: Omit<StyleVariant, 'key'>): StyleVariant => ({ key: variantKey(variant), ...variant })

const looks = (build: (poiStyle: PoiStyleId, hdRoads: boolean) => Omit<StyleVariant, 'key'>) =>
  POI_STYLES.flatMap(poiStyle => [true, false].map(hdRoads => withKey(build(poiStyle, hdRoads))))

/** Every exported style: standard in both flavors, hybrid, then aerial. */
export function styleVariants(): StyleVariant[] {
  const standard = MAP_STYLE_IDS.flatMap(mapStyle =>
    FLAVORS.flatMap(flavor => looks((poiStyle, hdRoads) => ({ basemap: 'standard', mapStyle, flavor, poiStyle, hdRoads }))),
  )
  const hybrid = MAP_STYLE_IDS.flatMap(mapStyle =>
    looks((poiStyle, hdRoads) => ({ basemap: 'hybrid', mapStyle, flavor: 'dark', poiStyle, hdRoads })),
  )
  const aerial = MAP_STYLE_IDS.map(mapStyle => withKey({ basemap: 'satellite', mapStyle, flavor: 'light' }))
  return [...standard, ...hybrid, ...aerial]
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

/** The palette's colour for each category in `flavor`. */
export function categoryColors(palette: PlaceCategoryDefinition[], flavor: FlavorId): Record<string, string> {
  return Object.fromEntries(palette.map(c => [c.id, c.colors[flavor]]))
}

/** Every category's badge colours in each flavor, as the basemap paints its POIs. */
export function poiBadgeColorsFile(palette: PlaceCategoryDefinition[]): Record<FlavorId, Record<string, PoiBadgeColors>> {
  return Object.fromEntries(
    FLAVORS.map(flavor => {
      const colors = categoryColors(palette, flavor)
      return [flavor, Object.fromEntries(palette.map(c => [c.id, poiBadgeColors(c.id, flavor, colors)]))]
    }),
  ) as Record<FlavorId, Record<string, PoiBadgeColors>>
}

/** What `composeBadge` draws a badge from, in CSS pixels; the glyph is a fraction of the plate. */
export const POI_BADGE_METRICS = {
  plateSize: MARKER_PLATE_SIZE,
  glyphRatio: MARKER_GLYPH_RATIO,
  ringWidth: MARKER_BADGE_RING_WIDTH,
  liftBlur: LIFT_BLUR,
  liftDrop: LIFT_DROP,
}

/**
 * Each flavor's building shading as the engine takes it, with `edgeWidth` in CSS pixels, each map style's overrides on
 * top, and the style light's intensity for `shadeLight`.
 */
export function shadingFile() {
  return Object.fromEntries(
    FLAVORS.map(flavor => [
      flavor,
      {
        options: { ...flavorShading(flavor), facades: FACADE_FLAVOR[flavor] },
        themes: Object.fromEntries(MAP_STYLE_IDS.map(style => [style, themeShading(style, flavor) ?? {}])),
        styleLightIntensity: LIGHT_INTENSITY[flavor],
      },
    ]),
  )
}

/** Each shadow mode as the engine's visibility settings. */
export function shadowModesFile() {
  return Object.fromEntries(Object.values(ShadowMode).map(mode => [mode, shadowModeShading(mode)]))
}

/** Points through the plants' year at which the landmarks' seasonal surfaces are sampled; the apps interpolate between them. */
export const LANDMARK_SURFACE_SAMPLES = 24

const SURFACE_ORDER: (keyof LandmarkSurfaces)[] = ['foliage', 'foliageAlt', 'bark', 'grass', 'path', 'pathCasing']

/** The engine's 18 surface floats: foliage, foliage alt, bark, grass, path and path casing, sRGB 0-1. */
export function surfaceFloats(surfaces: LandmarkSurfaces): number[] {
  return SURFACE_ORDER.flatMap(key => surfaces[key].map(c => Math.round(c * 1e4) / 1e4))
}

/** The landmarks' source and, per map style and flavor, their surfaces with seasons off (`held`) and through the year (`seasonal`). */
export function landmarksFile() {
  const surfaces = (flavor: FlavorId, style: MapStyleId, seasons: boolean, year: number) =>
    surfaceFloats(seasonalLandmarkFlavor(flavor, style, seasons, year).surfaces)
  return {
    sourceId: LANDMARK_SOURCE,
    sourceLayer: LANDMARK_TILES,
    surfaces: Object.fromEntries(MAP_STYLE_IDS.map(style => [
      style,
      Object.fromEntries(FLAVORS.map(flavor => [flavor, {
        held: surfaces(flavor, style, false, MIDSUMMER),
        seasonal: Array.from({ length: LANDMARK_SURFACE_SAMPLES }, (_, i) => surfaces(flavor, style, true, i / LANDMARK_SURFACE_SAMPLES)),
      }])),
    ])),
  }
}
