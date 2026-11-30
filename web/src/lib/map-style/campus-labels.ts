/**
 * Names of campuses, parks, hospitals and airports, centred on their grounds
 * once the grounds read as an area, as Mapbox Standard draws them. Barrelman
 * serves one point per place with the zoom it takes over from the POI, under
 * the same feature id as the basemap's POI, so that POI hides from that zoom
 * and a click on the name opens the same place.
 */
import { CAMPUS_TILES, DETAIL_SOURCE } from './detail-layers'
import { combineFilters } from './combine-filters'

export const CAMPUS_LABELS_LAYER = 'Campus labels'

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

/** The name alone, larger, in the POI's own face and category ink. */
function campusLabelLayer(poi: any): any {
  const pick = (o: Record<string, unknown> = {}, keys: string[]) =>
    Object.fromEntries(keys.filter(k => k in o).map(k => [k, o[k]]))
  return {
    id: CAMPUS_LABELS_LAYER,
    type: 'symbol',
    source: DETAIL_SOURCE,
    'source-layer': CAMPUS_TILES,
    minzoom: 13,
    filter: ['all', ['has', 'name'], ['>=', ['zoom'], ['to-number', ['get', 'label_zoom']]]],
    layout: {
      ...pick(poi.layout, ['text-font', 'text-line-height']),
      'text-field': ['get', 'name'],
      'text-size': 18,
      'text-max-width': 8,
      'text-anchor': 'center',
      'text-padding': 4,
      'symbol-sort-key': ['to-number', ['get', 'label_zoom']],
    },
    paint: { ...pick(poi.paint, ['text-color', 'text-halo-color', 'text-halo-width', 'text-halo-blur']), 'text-opacity': 1 },
  }
}

/** Above the POI layer, so a campus's name wins the space from the small places on its grounds. */
export function withCampusLabels(layers: any[], poiLayer: string): any[] {
  const poi = layers.find(l => l.id === poiLayer)
  if (!poi) return layers
  const at = layers.indexOf(poi) + 1
  return [...layers.slice(0, at), campusLabelLayer(poi), ...layers.slice(at)]
}
