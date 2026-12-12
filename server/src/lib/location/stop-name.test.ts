import { describe, expect, test } from 'bun:test'
import { labelFromPlaces, matchSavedPlace, mergeSavedStays, type SavedPlace } from './stop-name'
import {
  ADDRESS_POINT,
  CHURCH,
  CHURCH_NODE,
  HOME,
  HOUSE,
  PLACES_AT_STAY,
  STAY,
  area,
  point,
} from './stop-name.fixtures'
import type { LocationHistoryEntry } from '../../types/location-history.types'
import { TravelMode } from '../../types/unified-routing.types'

describe('matchSavedPlace', () => {
  test('finds Home a few metres from the stay', () => {
    expect(matchSavedPlace(STAY, [HOME])?.id).toBe('bm-home')
  })

  test('leaves Home 80 m away unmatched', () => {
    expect(matchSavedPlace(STAY, [{ ...HOME, lat: STAY.lat + 0.00072 }])).toBeNull()
  })

  test('holds other bookmarks to a tighter radius than Home', () => {
    const cafe: SavedPlace = { id: 'bm-cafe', name: 'Cafe', frequentType: null, lat: STAY.lat + 0.0003, lng: STAY.lng }
    expect(matchSavedPlace(STAY, [cafe])).toBeNull()
    expect(matchSavedPlace(STAY, [{ ...cafe, frequentType: 'work' }])?.id).toBe('bm-cafe')
  })

  test('prefers the closer saved place relative to its radius', () => {
    const neighbour: SavedPlace = { id: 'bm-n', name: 'Neighbour', frequentType: null, lat: STAY.lat, lng: STAY.lng + 0.00002 }
    const farHome = { ...HOME, lat: STAY.lat + 0.0004 }
    expect(matchSavedPlace(STAY, [farHome, neighbour])?.id).toBe('bm-n')
  })

  test('matches a bookmark whose footprint holds the stay, however far its pin is', () => {
    const museum = area('way/77', 'Brooklyn Museum', 'tourism/museum', { south: 40.67, north: 40.673, west: -73.965, east: -73.962 })
    const pin: SavedPlace = { id: 'bm-museum', name: 'Brooklyn Museum', frequentType: null, lat: 40.6712, lng: -73.9636, externalIds: { osm: 'way/77' } }
    expect(matchSavedPlace({ lat: 40.6725, lng: -73.9625 }, [pin], [museum])?.id).toBe('bm-museum')
    expect(matchSavedPlace({ lat: 40.6725, lng: -73.9625 }, [pin], [])).toBeNull()
  })
})

describe('labelFromPlaces', () => {
  test('names a stay at 139 Rogers Ave by its address, not the church next door', () => {
    expect(labelFromPlaces(STAY, PLACES_AT_STAY)).toEqual({ kind: 'address', name: '139 Rogers Avenue', locality: 'Brooklyn' })
  })

  test('falls back to the nearest address point when no building is mapped', () => {
    expect(labelFromPlaces(STAY, [CHURCH_NODE, CHURCH, ADDRESS_POINT])).toMatchObject({ name: '139 Rogers Avenue' })
  })

  test('names a stay inside a place by that place', () => {
    const inChurch = { lat: 40.67636, lng: -73.953 }
    expect(labelFromPlaces(inChurch, PLACES_AT_STAY)).toEqual({
      kind: 'place',
      name: 'Judah International Christian Center',
      locality: 'Brooklyn',
    })
  })

  test('counts a point place only when it shares the stay’s building', () => {
    const shop = point('node/3', 'Corner Deli', 'shop/convenience', { lat: 40.67618, lng: -73.95302 })
    expect(labelFromPlaces(STAY, [shop, HOUSE])).toMatchObject({ kind: 'place', name: 'Corner Deli' })
    expect(labelFromPlaces(STAY, [shop, ADDRESS_POINT])).toMatchObject({ kind: 'address' })
  })

  test('skips areas too large to say what the stay was at', () => {
    const park = area('way/9', 'Prospect Park', 'leisure/park', { south: 40.65, north: 40.68, west: -73.98, east: -73.95 })
    expect(labelFromPlaces(STAY, [park, ...PLACES_AT_STAY])).toMatchObject({ name: '139 Rogers Avenue' })
  })

  test('returns nothing when no address or place is close', () => {
    expect(labelFromPlaces(STAY, [CHURCH_NODE])).toBeNull()
  })
})

describe('mergeSavedStays', () => {
  const stop = (id: string, start: string, end: string, bookmarkId?: string): LocationHistoryEntry => ({
    type: 'stop',
    id,
    name: 'Home',
    address: null,
    coordinate: STAY,
    startTime: start,
    endTime: end,
    duration: 0,
    bookmarkId,
  })

  test('joins back-to-back stays at one saved place', () => {
    const merged = mergeSavedStays([
      stop('a', '2026-12-11T22:00:00Z', '2026-12-12T03:00:00Z', 'bm-home'),
      stop('b', '2026-12-12T03:05:00Z', '2026-12-12T14:00:00Z', 'bm-home'),
      { type: 'segment', id: 's', mode: TravelMode.WALKING, startTime: '', endTime: '', duration: 0, distance: 1, geometry: [], fromStopId: 'b' },
    ])
    expect(merged).toHaveLength(2)
    expect(merged[0]).toMatchObject({ id: 'a', endTime: '2026-12-12T14:00:00.000Z', duration: 16 * 3600 })
    expect(merged[1]).toMatchObject({ fromStopId: 'a' })
  })

  test('keeps stays apart when either is not a saved place', () => {
    expect(
      mergeSavedStays([stop('a', '2026-12-11T22:00:00Z', '2026-12-12T03:00:00Z'), stop('b', '2026-12-12T03:05:00Z', '2026-12-12T14:00:00Z')]),
    ).toHaveLength(2)
  })
})
