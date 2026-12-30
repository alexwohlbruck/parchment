import type { LayerSpecification, SourceSpecification, StyleSpecification } from 'maplibre-gl'
import type { FlavorId } from './tokens'
import { buildTileUrl } from './tile-urls'
import { TERRAIN_ATTRIBUTION, TERRAIN_TILES } from './terrain'

/** The watch's topographic map (spec 31n): the watch style plus relief, contours, trails and peaks. */
export type ElevationUnit = 'm' | 'ft'

export const OUTDOORS_VARIANTS = [
  { key: 'outdoors-light', flavor: 'light', unit: 'm' },
  { key: 'outdoors-dark', flavor: 'dark', unit: 'm' },
  { key: 'outdoors-light-ft', flavor: 'light', unit: 'ft' },
  { key: 'outdoors-dark-ft', flavor: 'dark', unit: 'ft' },
] as const satisfies readonly { key: string; flavor: FlavorId; unit: ElevationUnit }[]

export const CONTOURS_SOURCE = 'contours'
export const HILLSHADE_SOURCE = 'hillshade-dem'

/** Barrelman's contour archive: z10–13, drawn deeper by overzoom. */
const CONTOURS_MINZOOM = 10
const CONTOURS_MAXZOOM = 13
/** Hillshade past this is drawn from upsampled tiles: finer relief costs the renderer more than it shows on a watch. */
const HILLSHADE_MAXZOOM = 12

const PALETTE = {
  light: {
    contour: 'hsl(28, 32%, 48%)',
    contourOpacity: 0.32,
    indexOpacity: 0.6,
    labelHalo: 'hsl(42, 24%, 94%)',
    shadow: 'hsl(30, 18%, 28%)',
    highlight: 'hsla(45, 40%, 98%, 0.35)',
    accent: 'hsl(30, 25%, 40%)',
    shadeStrength: 0.35,
    trail: 'hsl(8, 62%, 46%)',
    trailhead: 'hsl(142, 52%, 34%)',
    peak: 'hsl(28, 30%, 26%)',
  },
  dark: {
    contour: 'hsl(34, 22%, 62%)',
    contourOpacity: 0.2,
    indexOpacity: 0.42,
    labelHalo: 'hsl(220, 18%, 14%)',
    shadow: 'hsl(0, 0%, 0%)',
    highlight: 'hsla(0, 0%, 100%, 0.06)',
    accent: 'hsl(0, 0%, 0%)',
    shadeStrength: 0.45,
    trail: 'hsl(10, 70%, 64%)',
    trailhead: 'hsl(142, 46%, 52%)',
    peak: 'hsl(34, 24%, 78%)',
  },
} as const

const LABEL_FONT = ['Geist Medium']

const contourLayer = (unit: ElevationUnit) => (unit === 'm' ? 'contour' : 'contour_ft')

/** The two sources the outdoors layers read, as the export's tile server names them. */
export function outdoorsSources(tileServerUrl: string): Record<string, SourceSpecification> {
  return {
    [CONTOURS_SOURCE]: {
      type: 'vector',
      tiles: [buildTileUrl(tileServerUrl, CONTOURS_SOURCE)],
      minzoom: CONTOURS_MINZOOM,
      maxzoom: CONTOURS_MAXZOOM,
      attribution: TERRAIN_ATTRIBUTION,
    },
    [HILLSHADE_SOURCE]: {
      type: 'raster-dem',
      tiles: [TERRAIN_TILES],
      encoding: 'terrarium',
      tileSize: 512,
      maxzoom: HILLSHADE_MAXZOOM,
      attribution: TERRAIN_ATTRIBUTION,
    },
  }
}

/** Under the water and everything built: shaded relief, then the contour lines. */
export function reliefLayers(flavor: FlavorId, unit: ElevationUnit): LayerSpecification[] {
  const c = PALETTE[flavor]
  const layer = contourLayer(unit)
  return [
    {
      id: 'Hillshade',
      type: 'hillshade',
      source: HILLSHADE_SOURCE,
      paint: {
        'hillshade-shadow-color': c.shadow,
        'hillshade-highlight-color': c.highlight,
        'hillshade-accent-color': c.accent,
        'hillshade-exaggeration': c.shadeStrength,
        'hillshade-illumination-direction': 315,
      },
    },
    {
      id: 'Contour',
      type: 'line',
      source: CONTOURS_SOURCE,
      'source-layer': layer,
      filter: ['!=', ['get', 'idx'], 1],
      layout: { 'line-join': 'round' },
      paint: {
        'line-color': c.contour,
        'line-opacity': c.contourOpacity,
        'line-width': ['interpolate', ['linear'], ['zoom'], 10, 0.5, 14, 0.8, 17, 1.1],
      },
    },
    {
      id: 'Contour index',
      type: 'line',
      source: CONTOURS_SOURCE,
      'source-layer': layer,
      filter: ['==', ['get', 'idx'], 1],
      layout: { 'line-join': 'round' },
      paint: {
        'line-color': c.contour,
        'line-opacity': c.indexOpacity,
        'line-width': ['interpolate', ['linear'], ['zoom'], 10, 0.9, 14, 1.4, 17, 1.9],
      },
    },
  ]
}

/** Over the roads: walking trails by difficulty. */
export function trailLayers(flavor: FlavorId): LayerSpecification[] {
  const c = PALETTE[flavor]
  const isTrail: unknown = ['all', ['==', ['geometry-type'], 'LineString'], ['match', ['get', 'class'], ['path', 'track'], true, false], ['!=', ['get', 'brunnel'], 'tunnel']]
  const demanding = ['match', ['get', 'sac_scale'], ['demanding_mountain_hiking', 'alpine_hiking', 'demanding_alpine_hiking', 'difficult_alpine_hiking'], true, false]
  return [
    {
      id: 'Trail',
      type: 'line',
      source: 'openmaptiles',
      'source-layer': 'transportation',
      minzoom: 12,
      filter: isTrail as never,
      layout: { 'line-cap': 'butt', 'line-join': 'round' },
      paint: {
        'line-color': c.trail,
        'line-opacity': ['case', ['in', ['get', 'trail_visibility'], ['literal', ['bad', 'horrible', 'no']]], 0.55, 0.9],
        'line-width': ['interpolate', ['linear'], ['zoom'], 12, 1, 15, 1.8, 18, 3],
        'line-dasharray': ['case', demanding, ['literal', [1, 1.5]], ['literal', [3, 1.5]]] as never,
      },
    },
  ]
}

/** Among the labels: contour heights on index lines, peaks and saddles with their height, trailheads. */
export function outdoorsLabelLayers(flavor: FlavorId, unit: ElevationUnit): LayerSpecification[] {
  const c = PALETTE[flavor]
  const ele = unit === 'm' ? ['get', 'ele'] : ['get', 'ele_ft']
  return [
    {
      id: 'Contour labels',
      type: 'symbol',
      source: CONTOURS_SOURCE,
      'source-layer': contourLayer(unit),
      minzoom: 12,
      filter: ['==', ['get', 'idx'], 1],
      layout: {
        'symbol-placement': 'line',
        'symbol-spacing': 320,
        'text-field': ['to-string', ['get', 'ele']],
        'text-font': LABEL_FONT,
        'text-size': ['interpolate', ['linear'], ['zoom'], 12, 10, 16, 12],
        'text-rotation-alignment': 'map',
        'text-pitch-alignment': 'viewport',
        'symbol-avoid-edges': true,
      },
      paint: { 'text-color': c.contour, 'text-halo-color': c.labelHalo, 'text-halo-width': 1.5 },
    },
    {
      id: 'Trailheads',
      type: 'circle',
      source: 'openmaptiles',
      'source-layer': 'poi',
      minzoom: 12,
      filter: ['any', ['==', ['get', 'subclass'], 'trailhead'], ['==', ['get', 'class'], 'trailhead']],
      paint: {
        'circle-color': c.trailhead,
        'circle-radius': ['interpolate', ['linear'], ['zoom'], 12, 3.5, 16, 6],
        'circle-stroke-color': c.labelHalo,
        'circle-stroke-width': 1.5,
      },
    },
    {
      id: 'Peaks',
      type: 'symbol',
      source: 'openmaptiles',
      'source-layer': 'mountain_peak',
      minzoom: 10,
      filter: ['match', ['get', 'class'], ['peak', 'volcano', 'saddle'], true, false],
      layout: {
        'symbol-sort-key': ['to-number', ['get', 'rank'], 99],
        'text-field': [
          'format',
          ['match', ['get', 'class'], 'saddle', '⌒', '▲'], {},
          ['case', ['has', 'name'], ['concat', ' ', ['get', 'name']], ''], {},
          ['case', ['has', unit === 'm' ? 'ele' : 'ele_ft'], ['concat', '\n', ['to-string', ele], unit === 'm' ? ' m' : ' ft'], ''], { 'font-scale': 0.85 },
        ] as never,
        'text-font': LABEL_FONT,
        'text-size': ['interpolate', ['linear'], ['zoom'], 10, 11, 15, 13.5],
        'text-anchor': 'top',
        'text-max-width': 8,
        'symbol-avoid-edges': true,
      },
      paint: { 'text-color': c.peak, 'text-halo-color': c.labelHalo, 'text-halo-width': 1.5 },
    },
  ]
}

const isWater = (l: LayerSpecification) => 'source-layer' in l && (l['source-layer'] === 'waterway' || l['source-layer'] === 'water')
const isRoad = (l: LayerSpecification) => l.type === 'line' && 'source-layer' in l && l['source-layer'] === 'transportation'
const isLabel = (l: LayerSpecification) => l.type === 'symbol'

function insertAt(layers: LayerSpecification[], index: number, added: LayerSpecification[]) {
  const at = index < 0 ? layers.length : index
  return [...layers.slice(0, at), ...added, ...layers.slice(at)]
}

/** The watch style made topographic, with heights in `unit`. */
export function outdoorsStyle(
  watch: StyleSpecification,
  { name, flavor, unit, tileServerUrl }: { name: string; flavor: FlavorId; unit: ElevationUnit; tileServerUrl: string },
): StyleSpecification {
  let layers = insertAt(watch.layers, watch.layers.findIndex(isWater), reliefLayers(flavor, unit))
  const lastRoad = layers.reduce((last, l, i) => (isRoad(l) ? i : last), -1)
  layers = insertAt(layers, lastRoad + 1, trailLayers(flavor))
  const lastLine = layers.reduce((last, l, i) => (isRoad(l) ? i : last), -1)
  layers = insertAt(layers, layers.findIndex((l, i) => i > lastLine && isLabel(l)), outdoorsLabelLayers(flavor, unit))
  return { ...watch, name, sources: { ...watch.sources, ...outdoorsSources(tileServerUrl) }, layers }
}
