/** What a person finds their way by: entrances, station stairs, lifts. A mini dot from mid zoom, a small square sign once close in. */
import { DETAIL_SOURCE } from './detail-layers'

export const FIXTURE_LAYER = 'Fixtures'
export const FIXTURE_DOTS_LAYER = 'Fixture dots'
export const FIXTURE_TILES = 'fixtures'

/** Style `state` key: `;`-delimited OSM ids of the fixtures a floor plan draws on their own level. */
export const INDOOR_FIXTURES_STATE = 'indoorFixtures'

/** The sprite's square badge for a glyph, in transit signage colours; `@token`s are resolved by `build.ts`. */
export const tileBadge = (art: unknown) => [
  'concat', 'poi|tile-', art,
  '|', '@poi_transit_plate', '|', '@poi_transit_ink', '|', '@poi_transit_ring', '|', '@poi_lift',
]

/** Asked of the detail bundle once it carries fixtures, past the day-long tile caches. */
export const withFixtures = (url: string) => `${url}${url.includes('?') ? '&' : '?'}fixtures=1`

const kind = ['get', 'kind']

/** Zoom each kind appears at as a dot, and turns into its sign: station entrances first, a building's own doors last. */
export const FIXTURE_ZOOMS = {
  dot: { station_entrance: 15, elevator: 16, entrance: 17 },
  sign: { station_entrance: 16, elevator: 17, entrance: 19 },
}

const zoomOf = (zooms: Record<string, number>) =>
  ['match', kind, 'station_entrance', zooms.station_entrance, 'elevator', zooms.elevator, zooms.entrance]

const notIndoor = ['!', ['in', ['concat', ';', ['get', 'id'], ';'], ['global-state', INDOOR_FIXTURES_STATE]]]
const sortKey = ['match', kind, 'station_entrance', 0, 'elevator', 1, 2]

/** A mini dot in the sign's own blue, see-through, never in a label's way, until the sign takes over. */
function fixtureDotLayer(): any {
  return {
    id: FIXTURE_DOTS_LAYER,
    type: 'symbol',
    source: DETAIL_SOURCE,
    'source-layer': FIXTURE_TILES,
    minzoom: FIXTURE_ZOOMS.dot.station_entrance,
    filter: ['all', ['>=', ['zoom'], zoomOf(FIXTURE_ZOOMS.dot)], ['<', ['zoom'], zoomOf(FIXTURE_ZOOMS.sign)], notIndoor],
    layout: {
      'icon-image': 'circle',
      'icon-size': ['interpolate', ['linear'], ['zoom'], 15, 0.22, 18, 0.32],
      'icon-allow-overlap': true,
      'icon-ignore-placement': true,
      'symbol-sort-key': sortKey,
    },
    paint: {
      'icon-color': '@poi_transit_ring',
      'icon-halo-color': '@poi_transit_plate',
      'icon-halo-width': 1,
      'icon-opacity': 0.7,
    },
  }
}

function fixtureSignLayer(): any {
  return {
    id: FIXTURE_LAYER,
    type: 'symbol',
    source: DETAIL_SOURCE,
    'source-layer': FIXTURE_TILES,
    minzoom: FIXTURE_ZOOMS.sign.station_entrance,
    filter: ['all', ['>=', ['zoom'], zoomOf(FIXTURE_ZOOMS.sign)], notIndoor],
    layout: {
      'icon-image': tileBadge(['match', kind, 'station_entrance', 'entrance', 'elevator', 'elevator', 'entrance-alt1']),
      'icon-size': ['interpolate', ['linear'], ['zoom'], 16, 0.56, 17, 0.66, 19, 0.8],
      'icon-padding': 2,
      'symbol-sort-key': sortKey,
    },
  }
}

/** Dots under the signs, both under the places. */
export function fixtureLayers(): any[] {
  return [fixtureDotLayer(), fixtureSignLayer()]
}
