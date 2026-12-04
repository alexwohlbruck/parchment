// Layer specs for stations, their names and bullet strips, and the bullets riding the
// ribbons, as style JSON. Filters are structural only: time and class gating happen
// on the features themselves.

import type { Expr } from './expressions'
import { ISOLATION_WIDTH } from './isolation'
import { emissive } from './ribbon-layers'

export const LABEL_FONT = ['Geist SemiBold']
const LABEL_FONT_ITALIC = ['Geist Regular']
const STATION_LINE_HEIGHT = 1.05

export const STATION_MARKERS = 'portolan-station-markers'
export const STATION_LABELS = 'portolan-station-labels'
export const STATION_LABELS_HI = 'portolan-station-labels-hi'
export const CATS = 'portolan-cats'
export const CAT_TEXT = 'portolan-cat-text'

/** The zoom each station layer appears at: the network's usual gate, or none once the stops are the subject. */
export const STATION_ZOOM = {
  [STATION_MARKERS]: { usual: 11, narrowed: 0 },
  [STATION_LABELS]: { usual: 11, narrowed: 0 },
} as const
const BULLET_ROW_ZOOM = { usual: 13.5, narrowed: 0 }

const MARKER_SIZE_STOPS: [zoom: number, size: number][] = [
  [11, 0.38],
  [12, 0.5],
  [14, 1],
]

/** Station dots follow the width of the line they sit on, which draws wider when narrowed to. */
export function markerSize(narrowed: boolean): Expr {
  const scale = narrowed ? ISOLATION_WIDTH : 1
  return ['interpolate', ['linear'], ['zoom'], ...MARKER_SIZE_STOPS.flatMap(([zoom, size]) => [zoom, size * scale])]
}

/** The bullet strip under a station name, from the zoom there is room for it. */
export function bulletRowImage(narrowed: boolean): Expr {
  return ['step', ['zoom'], '', narrowed ? BULLET_ROW_ZOOM.narrowed : BULLET_ROW_ZOOM.usual, ['coalesce', ['get', 'brow'], '']]
}

export interface SymbolLayerOptions {
  source: string
  mapbox: boolean
  /** The fork's symbol-anchor-offset; without it bullets can't ride the ribbons and are left out. */
  anchorOffsets: boolean
  labelFont: string[]
  /** Text colour and halo for station names over this basemap. */
  labelPaint: Record<string, unknown>
}

/** The symbol stack in draw order, bottom first; all of it sits above every ribbon. */
export function symbolLayers(o: SymbolLayerOptions): any[] {
  // On Mapbox Standard the symbols take the `top` slot: above POI labels, behind place labels.
  const slot = o.mapbox ? { slot: 'top' } : {}
  const labelPaint = { ...o.labelPaint, ...emissive('text', o.mapbox) }

  const imp: Expr = ['coalesce', ['get', 'imp'], 0]
  const isMarker: Expr = ['==', ['get', 'ftype'], 'marker']
  const isStation: Expr = ['==', ['get', 'ftype'], 'station']
  const layers: any[] = []

  // Every dot appears at once: a half-drawn set of stops reads as missing data.
  layers.push({
    id: STATION_MARKERS,
    ...slot,
    type: 'symbol',
    source: o.source,
    minzoom: 11,
    filter: isMarker,
    paint: { ...emissive('icon', o.mapbox) },
    layout: {
      // A dot's slot offset is baked into its image, so rotation carries it to the right side of the corridor.
      'icon-image': ['get', 'icon'],
      'icon-size': markerSize(false),
      'icon-rotate': ['get', 'bearing'],
      'icon-rotation-alignment': 'map',
      'icon-allow-overlap': true,
      'icon-ignore-placement': true,
    },
  })

  if (o.anchorOffsets) {
    // Each bullet rides the band that draws at its zoom, so its lateral offset matches the ribbon under it.
    const isCat: Expr = ['==', ['get', 'ftype'], 'cat']
    const catBand = (b: number, text: boolean): Expr => [
      'all',
      isCat,
      ['==', ['get', 'band'], b],
      ['==', ['coalesce', ['get', 'text'], false], text],
    ]
    const catBandStep = (text: boolean): Expr => [
      'step',
      ['zoom'],
      catBand(0, text),
      13,
      catBand(13, text),
      14,
      catBand(14, text),
      15,
      catBand(15, text),
    ]
    const catAnchorOffset: Expr = ['interpolate', ['linear'], ['zoom'], 11, ['get', 'veclo'], 14, ['get', 'vec']]
    layers.push({
      id: CATS,
      ...slot,
      type: 'symbol',
      source: o.source,
      minzoom: 12,
      filter: catBandStep(false),
      layout: {
        'icon-image': ['concat', 'blt-', ['get', 'hex'], '-', ['coalesce', ['get', 'shape'], ''], '-', ['get', 'label']],
        // Junior to everything: bullets collide with each other but never suppress anything else.
        'icon-allow-overlap': false,
        'icon-ignore-placement': true,
        'symbol-anchor-offset': catAnchorOffset,
        'symbol-anchor-offset-alignment': 'map',
      },
    })
    // Routes named in words ("Orange Line") are set as text along the ribbon, not as bullets.
    layers.push({
      id: CAT_TEXT,
      ...slot,
      type: 'symbol',
      source: o.source,
      minzoom: 12,
      filter: catBandStep(true),
      layout: {
        'text-field': ['get', 'label'],
        'text-font': LABEL_FONT_ITALIC,
        'text-size': ['interpolate', ['linear'], ['zoom'], 12, 10, 16, 13],
        'text-rotate': ['get', 'ang'],
        'text-rotation-alignment': 'map',
        'text-pitch-alignment': 'viewport',
        'text-allow-overlap': false,
        'text-ignore-placement': true,
        'text-padding': 3,
        'symbol-anchor-offset': catAnchorOffset,
        'symbol-anchor-offset-alignment': 'map',
      },
      paint: {
        'text-color': ['concat', '#', ['get', 'hex']],
        'text-halo-color': o.labelPaint['text-halo-color'],
        'text-halo-width': 1.6,
        ...emissive('text', o.mapbox),
      },
    })
  }

  // The bullet strip hangs below the last line of the name: its offset is the height of the
  // shaped text block in ems, so it moves with text-size across zoom and rank tier.
  const rankBump: Expr = ['case', ['>=', ['get', 'rank'], 8], 2.5, ['>=', ['get', 'rank'], 4], 1, 0]
  const rk: Expr = ['get', 'rank']
  const TEXT_TOP_EM = 0.5
  const GAP_EM = 0.3
  const [Z_LO, Z_HI, SIZE_LO, SIZE_HI] = [11, 16, 10, 13]
  const textSize: Expr = ['interpolate', ['linear'], ['zoom'], Z_LO, ['+', SIZE_LO, rankBump], Z_HI, ['+', SIZE_HI, rankBump]]
  const stripY = (size: number, rows: number): Expr => [
    'literal',
    [0, Math.round(10 * size * (TEXT_TOP_EM + STATION_LINE_HEIGHT * rows + GAP_EM)) / 10],
  ]
  // ["zoom"] is only legal at the top of an interpolate, so the rank and row cases go inside its stops.
  const bulletOffsetAt = (base: number): Expr => {
    const byRows = (size: number): Expr => ['match', ['get', 'nrows'], 2, stripY(size, 2), 3, stripY(size, 3), 4, stripY(size, 4), stripY(size, 1)]
    return ['case', ['>=', rk, 8], byRows(base + 2.5), ['>=', rk, 4], byRows(base + 1), byRows(base)]
  }
  const bulletOffset: Expr = ['interpolate', ['linear'], ['zoom'], Z_LO, bulletOffsetAt(SIZE_LO), Z_HI, bulletOffsetAt(SIZE_HI)]
  // Collision thins the labels, not the filter; from z15 a complex's merged label yields to its corridors'.
  const solo: Expr = ['<', ['coalesce', ['get', 'nmarkers'], 1], 2]
  const labelGate: Expr = ['step', ['zoom'], isStation, 15, ['all', isStation, solo]]
  const labelPadding: Expr = ['interpolate', ['linear'], ['zoom'], 11, 34, 12, 22, 13, 13, 14, 6, 16, 2]
  const nameLayout = (iconImage: Expr) => ({
    'text-field': ['get', 'name'],
    'text-font': o.labelFont,
    'text-line-height': STATION_LINE_HEIGHT,
    'symbol-sort-key': ['*', -1, imp],
    // A fixed top anchor keeps the strip attached under the name.
    'text-anchor': 'top',
    'text-offset': [0, TEXT_TOP_EM],
    'text-padding': labelPadding,
    'text-size': textSize,
    'icon-image': iconImage,
    'icon-anchor': 'top',
    'icon-offset': bulletOffset,
    'icon-optional': true,
  })
  layers.push({
    id: STATION_LABELS,
    ...slot,
    type: 'symbol',
    source: o.source,
    minzoom: 11,
    filter: labelGate,
    layout: nameLayout(bulletRowImage(false)),
    paint: labelPaint,
  })
  // A complex's corridors each get their own name and bullets at z15+.
  layers.push({
    id: STATION_LABELS_HI,
    ...slot,
    type: 'symbol',
    source: o.source,
    minzoom: 15,
    filter: ['all', isMarker, ['>=', ['coalesce', ['get', 'nmarkers'], 1], 2]],
    layout: nameLayout(['coalesce', ['get', 'brow'], '']),
    paint: labelPaint,
  })
  return layers
}
