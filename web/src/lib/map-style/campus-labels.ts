/**
 * Names of campuses, parks, hospitals and airports, centred on their grounds
 * once the grounds read as an area. Barrelman
 * serves one point per place with the zoom it takes over from the POI, under
 * the same feature id as the basemap's POI, so that POI hides from that zoom
 * and a click on the name opens the same place.
 */
import { CAMPUS_AREA_TILES, CAMPUS_TILES, DETAIL_SOURCE } from './detail-layers'
import { combineFilters } from './combine-filters'

export const CAMPUS_LABELS_LAYER = 'Campus labels'
export const CAMPUS_AREAS_LAYER = 'Campus areas'

/** Each kind of grounds in the theme's own land colour for it, and how strongly; anything else is a faint wash of ink. */
const AREA_TINTS: Array<[string[], string, number]> = [
  [['hospital', 'clinic', 'doctors', 'dentist'], '@hospital_fill_color', 1],
  [['school', 'university', 'college', 'kindergarten', 'childcare'], '@school_fill_color', 1],
  [['park', 'garden', 'nature_reserve', 'village_green', 'golf_course', 'recreation_ground', 'playground', 'dog_park', 'common', 'sport'], '@grass_fill_color', 0.35],
  [['cemetery', 'grave_yard'], '@cemetery_fill_color', 1],
  [['airport'], '@airport_zone_fill_color', 1],
]
const NEUTRAL_TINT = { color: '@label_ink_strong', opacity: 0.07 }

/** Style `state` key: basemap POI id → the zoom its campus label takes over. */
export const CAMPUS_STATE = 'campusLabels'

/** Basemap source-layers whose places a campus label stands in for. */
export const CAMPUS_PLACE_TILES = ['poi', 'aerodrome_label']

const takeovers = ['object', ['coalesce', ['global-state', CAMPUS_STATE], ['literal', {}]]]
const takeoverZoom = ['coalesce', ['get', ['to-string', ['id']], takeovers], 99]

/** A basemap place's filter, dropping it from the zoom its campus label takes over. */
export function withoutCampusPlaces(filter: unknown): unknown {
  return combineFilters([filter, ['<', ['zoom'], takeoverZoom]])
}

/** Asked of the detail bundle once it carries campus labels, past the day-long tile caches. */
export const withCampus = (url: string) => `${url}${url.includes('?') ? '&' : '?'}campus=1`

export function campusState() {
  return { [CAMPUS_STATE]: { default: {} } }
}

/** Basemap POI id → takeover zoom, from the campus features in view. */
export function campusTakeovers(features: { id?: string | number; properties?: Record<string, unknown> }[]) {
  const out: Record<string, number> = {}
  for (const f of features) {
    const zoom = Number(f.properties?.label_zoom)
    if (f.id != null && Number.isFinite(zoom)) out[String(f.id)] = zoom
  }
  return out
}

const CAMPUS_TEXT_SIZE = 16

/** The POI's own badge with the name under it, a size up, in the POI's face and category ink. */
function campusLabelLayer(poi: any): any {
  const pick = (o: Record<string, unknown> = {}, keys: string[]) =>
    Object.fromEntries(keys.filter(k => k in o).map(k => [k, o[k]]))
  const poiSize = typeof poi.layout?.['text-size'] === 'number' ? poi.layout['text-size'] : CAMPUS_TEXT_SIZE
  const [dx, dy] = (poi.layout?.['text-offset'] as [number, number] | undefined) ?? [0, 1.1]
  const scale = poiSize / CAMPUS_TEXT_SIZE
  return {
    id: CAMPUS_LABELS_LAYER,
    type: 'symbol',
    source: DETAIL_SOURCE,
    'source-layer': CAMPUS_TILES,
    minzoom: 13,
    filter: ['all', ['has', 'name'], ['>=', ['zoom'], ['to-number', ['get', 'label_zoom']]]],
    layout: {
      ...pick(poi.layout, ['text-font', 'text-line-height', 'icon-image', 'icon-size', 'icon-anchor']),
      'text-field': ['get', 'name'],
      'text-size': CAMPUS_TEXT_SIZE,
      'text-max-width': 8,
      'text-anchor': 'top',
      'text-offset': [dx * scale, dy * scale],
      'text-padding': 4,
      'symbol-sort-key': ['to-number', ['get', 'label_zoom']],
    },
    paint: {
      ...pick(poi.paint, ['text-color', 'text-halo-color', 'text-halo-width', 'text-halo-blur', 'icon-color', 'icon-halo-color', 'icon-halo-width']),
      'text-opacity': 1,
      'icon-opacity': 1,
    },
  }
}

function campusAreaLayer(): any {
  const kind = (pick: (tint: [string[], string, number]) => unknown, fallback: unknown) =>
    ['match', ['get', 'class'], ...AREA_TINTS.flatMap(t => [t[0], pick(t)]), fallback]
  return {
    id: CAMPUS_AREAS_LAYER,
    type: 'fill',
    source: DETAIL_SOURCE,
    'source-layer': CAMPUS_AREA_TILES,
    minzoom: 13,
    paint: {
      'fill-color': kind(t => t[1], NEUTRAL_TINT.color),
      'fill-opacity': ['interpolate', ['linear'], ['zoom'], 13, 0, 14, kind(t => t[2], NEUTRAL_TINT.opacity)],
      'fill-antialias': false,
    },
  }
}

/** Under the land cover, so a park's woods and lawns still show on its grounds. */
export function withCampusAreas(layers: any[]): any[] {
  const at = layers.findIndex(l => l['source-layer'] === 'landcover')
  if (at < 0) return layers
  return [...layers.slice(0, at), campusAreaLayer(), ...layers.slice(at)]
}

/** Above the POI layer, so a campus's name wins the space from the small places on its grounds. */
export function withCampusLabels(layers: any[], poiLayer: string): any[] {
  const poi = layers.find(l => l.id === poiLayer)
  if (!poi) return layers
  const at = layers.indexOf(poi) + 1
  return [...layers.slice(0, at), campusLabelLayer(poi), ...layers.slice(at)]
}
