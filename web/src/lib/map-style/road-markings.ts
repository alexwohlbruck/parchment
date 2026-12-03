/**
 * Lane-level roads at street zoom, from barrelman's road geometry: carriageways
 * at their real width with rounded kerb corners, lane and edge lines, stop and
 * yield lines, crosswalks, hatched medians and gores, speed hump chevrons, and
 * turn arrows and bike symbols from the sprite.
 *
 * The basemap's own roads fade to the same asphalt underneath, so against a
 * barrelman without this geometry a street still draws, only unpainted.
 */
import type { FlavorId } from './tokens'
import type { MapStyleId } from '@/types/map.types'
import { themeRoadSurface } from './themes'
import { DETAIL_SOURCE } from './detail-layers'
import { metres } from './metres'
import { CYCLING_SUFFIX } from './cycling.mjs'

export const ROAD_SURFACE_TILES = 'road_surfaces'
export const ROAD_MARKING_TILES = 'road_markings'
export const ROAD_GLYPH_TILES = 'road_glyphs'

/** Where the basemap hands roads over to the lane geometry; every lane layer fades in over the same span. */
const FROM = 16
const TO = FROM + 0.6
export const HD_FADE = [FROM, TO] as const
/** Where a signal's symbol has faded out, the 3D masts at its approaches having stood in from z17. */
const SIGNAL_UNTIL = 18.5

const COLORS: Record<FlavorId, { asphalt: string; kerb: string; island: string; white: string; crosswalk: string; yellow: string; green: string; greenCasing: string; red: string; signal: string; signalHalo: string }> = {
  light: {
    asphalt: 'hsl(218, 6%, 50%)',
    kerb: 'hsl(218, 7%, 38%)',
    island: 'hsl(88, 26%, 83%)',
    white: 'hsl(40, 20%, 97%)',
    crosswalk: 'hsl(40, 6%, 91%)',
    yellow: 'hsl(52, 88%, 56%)',
    green: 'hsl(150, 30%, 58%)',
    greenCasing: 'hsl(150, 28%, 44%)',
    red: 'hsl(9, 48%, 62%)',
    signal: 'hsl(210, 8%, 30%)',
    signalHalo: 'hsl(40, 20%, 97%)',
  },
  // Muted paint, mixed with the asphalt rather than see-through, so a fill
  // and its edge hairline do not double up.
  dark: {
    asphalt: 'hsl(222, 5%, 25%)',
    kerb: 'hsl(222, 6%, 16%)',
    island: 'hsl(150, 10%, 21%)',
    white: '#a4a29f',
    crosswalk: '#8f8e8c',
    yellow: '#bca83d',
    green: 'hsl(148, 20%, 33%)',
    greenCasing: 'hsl(148, 22%, 24%)',
    red: 'hsl(9, 26%, 33%)',
    signal: 'hsl(45, 10%, 78%)',
    signalHalo: 'hsl(222, 5%, 20%)',
  },
}

export const roadColors = (flavor: FlavorId, style?: MapStyleId) => ({ ...COLORS[flavor], ...themeRoadSurface(style, flavor) })

const fadeIn = ['interpolate', ['linear'], ['zoom'], FROM, 0, TO, 1]
/** Over a fill still fading in, an edge would draw darker than it; it waits for the fill. */
const edgeFadeIn = ['interpolate', ['linear'], ['zoom'], TO, 0, TO + 0.4, 1]

/** The basemap's at-grade and bridge road fills and casings. */
const ROAD_FILLS = ['Minor road', 'Major road', 'Highway', 'Minor road bridge', 'Major road bridge', 'Highway bridge']
const ROAD_CASINGS = ['Minor road outline', 'Major road outline', 'Highway outline', 'Minor road outline bridge', 'Major road outline bridge', 'Highway outline bridge']

/** The basemap's flat road tunnels, whose dashes would read as crosswalks over the street above. */
const ROAD_TUNNELS = ['Tunnel', 'Tunnel outline']
const UNDERGROUND = ['<', ['to-number', ['coalesce', ['get', 'layer'], 0]], 0]

/** The basemap's footpaths, over which a cycle track is painted. */
const PATHS = ['Path', 'Path bridge']
/** A cycleway, or a path designated for bikes: what a bridge deck paints green. */
const CYCLE_TRACK = ['any', ['==', ['get', 'subclass'], 'cycleway'],
  ['all', ['==', ['get', 'subclass'], 'path'], ['==', ['get', 'bicycle'], 'designated']]]
/** Walkers share it: designated for them too, and not split into a separate bike side. */
const SHARED = ['all', ['==', ['get', 'foot'], 'designated'], ['!=', ['get', 'segregated'], 'yes']]
/** Metres of kerb drawn outside a detailed road's edge. */
const ROAD_CASING = 0.3
/** Metres across a cycle track's paint, as barrelman lays one on a deck. */
const CYCLE_TRACK_WIDTH = 2.5
/** Metres of casing either side of it. */
const CYCLE_TRACK_CASING = 0.35
/** A shared path's green, in line widths: dash, gap. Broken up so it reads as a path bikes may use rather than a bike lane. */
const SHARED_DASH = [2, 1.5]

/**
 * A cycle track over a basemap path at street zoom, in the green and width a
 * deck paints one so it runs on unchanged off a bridge, over a darker casing.
 * Where walkers share it, the green is dashed and has no casing.
 */
export function cycleTrack(path: any, flavor: FlavorId): any[] {
  const green = COLORS[flavor].green
  const filter = path.filter ? ['all', path.filter, CYCLE_TRACK] : CYCLE_TRACK
  const base = {
    type: 'line',
    source: path.source,
    'source-layer': path['source-layer'],
    minzoom: FROM,
    layout: { 'line-cap': 'butt', 'line-join': 'round' },
  }
  const fill = { 'line-color': green, 'line-width': metres(CYCLE_TRACK_WIDTH), 'line-opacity': fadeIn }
  return [
    {
      ...base,
      id: `${path.id} cycle track casing`,
      filter: ['all', filter, ['!', SHARED]],
      paint: { 'line-color': COLORS[flavor].greenCasing, 'line-width': metres(CYCLE_TRACK_WIDTH + 2 * CYCLE_TRACK_CASING), 'line-opacity': fadeIn },
    },
    { ...base, id: `${path.id} cycle track`, filter: ['all', filter, ['!', SHARED]], paint: fill },
    { ...base, id: `${path.id} cycle track shared`, filter: ['all', filter, SHARED], paint: { ...fill, 'line-dasharray': SHARED_DASH } },
  ]
}

/**
 * Turn the basemap's roads to asphalt and drop their casings over the hand-off,
 * so the true-width carriageways read as the same road; and paint cycle tracks
 * over its paths.
 */
export function asphaltRoads(layers: any[], flavor: FlavorId, style?: MapStyleId): any[] {
  const asphalt = roadColors(flavor, style).asphalt
  return layers.flatMap(layer => {
    // Over the basemap's own cycling tints of the path, which would otherwise hide it.
    const path = PATHS.find(id => layer.id === `${id}${CYCLING_SUFFIX}`)
    if (path) return [layer, ...cycleTrack(layers.find(l => l.id === path), flavor)]
    if (ROAD_TUNNELS.includes(layer.id) && typeof (layer.paint?.['line-opacity'] ?? 1) === 'number') {
      const opacity = layer.paint?.['line-opacity'] ?? 1
      return { ...layer, paint: { ...layer.paint, 'line-opacity': ['interpolate', ['linear'], ['zoom'], FROM, opacity, TO, ['case', UNDERGROUND, 0, opacity]] } }
    }
    if (ROAD_FILLS.includes(layer.id) && typeof layer.paint?.['line-color'] !== 'object') {
      const color = layer.paint['line-color']
      return { ...layer, paint: { ...layer.paint, 'line-color': ['interpolate', ['linear'], ['zoom'], FROM, color, TO, asphalt] } }
    }
    if (layer.id === ONEWAY && typeof (layer.paint?.['icon-opacity'] ?? 1) === 'number') {
      const opacity = layer.paint?.['icon-opacity'] ?? 1
      const fade = (from: number, to: number) => ['interpolate', ['linear'], ['zoom'], FROM, from, TO, to]
      // Light on the asphalt, where the basemap's colour for light roads would vanish.
      return [{ ...layer, paint: { ...layer.paint, 'icon-opacity': fade(opacity, 0) } },
        onewayArrows({ ...layer, paint: { ...layer.paint, 'icon-color': roadColors(flavor, style).white, 'icon-opacity': fade(0, 0.6) } })]
    }
    if (ROAD_CASINGS.includes(layer.id) && typeof (layer.paint?.['line-opacity'] ?? 1) === 'number') {
      const opacity = layer.paint?.['line-opacity'] ?? 1
      return { ...layer, paint: { ...layer.paint, 'line-opacity': ['interpolate', ['linear'], ['zoom'], FROM, opacity, TO, 0] } }
    }
    return layer
  })
}

const ONEWAY = 'Oneway'

/** The basemap's one-way arrows moved off the centreline and onto the lanes as drawn. */
function onewayArrows(basemap: any): any {
  return {
    id: `${ONEWAY} lanes`,
    type: 'symbol',
    source: DETAIL_SOURCE,
    'source-layer': ROAD_GLYPH_TILES,
    minzoom: FROM,
    filter: ['==', ['get', 'glyph'], 'oneway'],
    layout: {
      'icon-image': basemap.layout['icon-image'],
      'icon-size': basemap.layout['icon-size'],
      'icon-padding': basemap.layout['icon-padding'],
      // The sprite points east; a glyph's direction is a bearing.
      'icon-rotate': ['-', ['get', 'direction'], 90],
      'icon-rotation-alignment': 'map',
    },
    paint: basemap.paint,
  }
}

/**
 * A theme's roads deepening from their map colour into the asphalt as the
 * zoom climbs, so a street is a light line across a city and a dark
 * carriageway close up, with or without the lane geometry over it.
 */
export function darkenRoads(layers: any[], flavor: FlavorId, mapStyle?: MapStyleId): any[] {
  const surface = themeRoadSurface(mapStyle, flavor)
  if (surface?.darkenFrom === undefined) return layers
  return layers.map(layer => ROAD_FILLS.includes(layer.id) && typeof layer.paint?.['line-color'] === 'string'
    ? { ...layer, paint: { ...layer.paint, 'line-color': ['interpolate', ['linear'], ['zoom'], surface.darkenFrom, layer.paint['line-color'], TO, surface.asphalt] } }
    : layer)
}

/** One band of lane geometry: at grade, or on bridges. */
export function roadMarkingLayers(flavor: FlavorId, bridge: boolean, mapStyle?: MapStyleId): any[] {
  const c = roadColors(flavor, mapStyle)
  const band = ['==', ['coalesce', ['get', 'bridge'], false], bridge]
  const suffix = bridge ? ' bridge' : ''
  const paint = ['match', ['get', 'color'], 'yellow', c.yellow, c.white]
  const line = (id: string, filter: any[], width: number, extra: Record<string, any> = {}, layout: Record<string, any> = {}) => ({
    id: `${id}${suffix}`,
    type: 'line',
    source: DETAIL_SOURCE,
    'source-layer': ROAD_MARKING_TILES,
    minzoom: FROM,
    filter: ['all', band, ...filter],
    layout: { 'line-cap': 'butt', 'line-join': 'round', ...layout },
    paint: { 'line-color': paint, 'line-width': metres(width, { minimum: 0.6 }), 'line-opacity': fadeIn, ...extra },
  })
  const kind = (k: string) => ['==', ['get', 'kind'], k]
  const pattern = (p: string) => ['==', ['get', 'pattern'], p]
  const style = (...s: string[]) => ['in', ['get', 'style'], ['literal', s]]
  const glyphScale = ['match', ['get', 'glyph'], ['road-bike', 'road-sharrow', 'road-walk'], 0.55, 1]
  // Fills draw without antialiasing; a hairline of the fill's own colour round
  // each one gives its edge a smooth one.
  const fill = (id: string, sourceLayer: string, filter: any, color: any) => [
    { id: `${id}${suffix}`, type: 'fill', source: DETAIL_SOURCE, 'source-layer': sourceLayer, minzoom: FROM, filter,
      paint: { 'fill-color': color, 'fill-opacity': fadeIn } },
    { id: `${id} edge${suffix}`, type: 'line', source: DETAIL_SOURCE, 'source-layer': sourceLayer, minzoom: FROM, filter,
      layout: { 'line-join': 'round' }, paint: { 'line-color': color, 'line-width': 1, 'line-opacity': edgeFadeIn } },
  ]
  const surface = ['all', band, ['!=', ['get', 'kind'], 'island']]
  return [
    // A kerb round the carriageway: centred on its edge and under every fill, so only the outer half shows.
    { id: `Road surface casing${suffix}`, type: 'line', source: DETAIL_SOURCE, 'source-layer': ROAD_SURFACE_TILES, minzoom: FROM, filter: surface,
      layout: { 'line-join': 'round' }, paint: { 'line-color': c.kerb, 'line-width': metres(2 * ROAD_CASING, { minimum: 1 }), 'line-opacity': fadeIn } },
    ...fill('Road surface', ROAD_SURFACE_TILES, ['all', band, ['!=', ['get', 'kind'], 'island']], c.asphalt),
    // A turning loop's island, over the basemap road that runs into its middle.
    ...fill('Road island', ROAD_SURFACE_TILES, ['all', band, ['==', ['get', 'kind'], 'island']], c.island),
    ...fill('Road lane fill', ROAD_MARKING_TILES, ['all', band, pattern('fill'), ['!=', ['get', 'color'], 'white']],
      ['match', ['get', 'color'], 'red', c.red, c.green]),
    ...fill('Road paint fill', ROAD_MARKING_TILES, ['all', band, pattern('fill'), ['==', ['get', 'color'], 'white']],
      ['match', ['get', 'kind'], 'crosswalk', c.crosswalk, c.white]),
    line('Road line', [['!', ['in', ['get', 'kind'], ['literal', ['crosswalk', 'stop', 'hatch']]]], pattern('solid')], 0.15),
    // The bars across a hatched median, gore or bike buffer.
    line('Road hatch', [kind('hatch'), pattern('solid')], 0.2),
    // Dashes are measured in line widths: on streets 3 m of paint and 6 m of
    // gap, on motorways the highway's 3 m and 9 m.
    line('Road line dashed', [pattern('dashed')], 0.12, { 'line-dasharray': [25, 50] }),
    line('Road line dashed long', [pattern('dashed_long')], 0.12, { 'line-dasharray': [25, 75] }),
    line('Road line double', [pattern('double')], 0.12, { 'line-gap-width': metres(0.15, { minimum: 0.6 }) }),
    line('Stop line', [kind('stop'), pattern('solid')], 0.45),
    // A zebra is one wide line, dashed into bars that run with the traffic.
    line('Crosswalk zebra', [kind('crosswalk'), pattern('solid'), style('zebra', 'ladder')], 3, { 'line-dasharray': [0.2, 0.2], 'line-color': c.white }),
    line('Crosswalk lines', [kind('crosswalk'), pattern('solid'), style('lines', 'ladder')], 0.25, { 'line-gap-width': metres(3), 'line-color': c.white }),
    {
      id: `Road glyph${suffix}`,
      type: 'symbol',
      // Paint on the road: our MapLibre fork leaves out the boost that keeps far labels legible.
      metadata: { 'parchment:decal': true },
      source: DETAIL_SOURCE,
      'source-layer': ROAD_GLYPH_TILES,
      minzoom: FROM,
      filter: ['all', band, PAINTED_GLYPH],
      layout: {
        'icon-image': ['get', 'glyph'],
        'icon-rotate': ['get', 'direction'],
        'icon-rotation-alignment': 'map',
        'icon-pitch-alignment': 'map',
        'icon-allow-overlap': true,
        'icon-ignore-placement': true,
        // A glyph is 40 px tall in the sprite and about 6 m on the road.
        // Bike and walker symbols are drawn at a person's scale, to fit inside a 1.5 m lane.
        // A size by zoom and feature is held at its top stop on any tile past it, and steep pitch loads
        // tiles past the map's zoom near the camera, so the top stop sits beyond any tile we load.
        'icon-size': ['interpolate', ['exponential', 2], ['zoom'],
          FROM, ['*', glyphScale, (6 * 2 ** FROM) / 63330 / 40], GLYPH_TOP_ZOOM, ['*', glyphScale, (6 * 2 ** GLYPH_TOP_ZOOM) / 63330 / 40]],
      },
      paint: { 'icon-color': c.white, 'icon-opacity': fadeIn },
    },
    ...(bridge ? [] : [signalLayer(flavor)]),
  ]
}

/** Zoom of the glyph size's top stop; its size there must stay under MapLibre's 255. */
const GLYPH_TOP_ZOOM = 26

/** Glyphs painted on the road; the rest name what stands beside it (see `map-objects/kinds/fixtures.ts`). */
const PAINTED_GLYPH = ['==', ['slice', ['to-string', ['get', 'glyph']], 0, 5], 'road-']

/** A traffic signal as a symbol, until its 3D signals stand in for it up close. */
export function signalLayer(flavor: FlavorId): any {
  return {
    id: 'Traffic signal',
    type: 'symbol',
    source: DETAIL_SOURCE,
    'source-layer': ROAD_GLYPH_TILES,
    minzoom: FROM,
    maxzoom: SIGNAL_UNTIL,
    filter: ['==', ['get', 'glyph'], 'traffic-signals'],
    layout: {
      'icon-image': 'traffic-signals',
      'icon-size': ['interpolate', ['linear'], ['zoom'], FROM, 0.6, SIGNAL_UNTIL, 0.85],
      'icon-allow-overlap': false,
      'icon-padding': 4,
    },
    paint: {
      'icon-color': COLORS[flavor].signal,
      'icon-halo-color': COLORS[flavor].signalHalo,
      'icon-halo-width': 1.5,
      'icon-opacity': ['interpolate', ['linear'], ['zoom'], FROM, 0, TO, 1, SIGNAL_UNTIL - 0.5, 1, SIGNAL_UNTIL, 0],
    },
  }
}
