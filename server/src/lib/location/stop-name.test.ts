import { describe, expect, test } from 'bun:test'
import { labelFromPlaces, matchSavedPlace, mergeSavedStays, nameAirportStays, type SavedPlace } from './stop-name'
import {
  ADDRESS_POINT,
  CAFE,
  CAFE_STAY,
  CORNER_BUILDING,
  LGA_AIRPORT,
  LGA_ATM,
  LGA_BRIDGE,
  LGA_STAY,
  LGA_TERMINAL_B,
  MALL,
  MALL_SHOPS,
  MALL_STAY,
  STATION,
  STATION_STAY,
  TICKET_MACHINE,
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
    const park = area('way/9', 'Gateway National Recreation Area', 'leisure/park', { south: 40.55, north: 40.7, west: -74.05, east: -73.9 })
    const district = area('way/10', 'Crown Heights', 'landuse/residential', { south: 40.66, north: 40.69, west: -73.97, east: -73.94 })
    expect(labelFromPlaces(STAY, [park, district, ...PLACES_AT_STAY])).toMatchObject({ name: '139 Rogers Avenue' })
  })

  test('returns nothing when no address or place is close', () => {
    expect(labelFromPlaces(STAY, [CHURCH_NODE])).toBeNull()
  })
})

describe('labelFromPlaces at venues', () => {
  const FIVE_MIN = 5 * 60

  test('names a stay at LaGuardia Terminal B by the airport and terminal, never the ATM', () => {
    const label = labelFromPlaces(LGA_STAY, [LGA_ATM, LGA_TERMINAL_B, LGA_AIRPORT], { duration: FIVE_MIN })
    expect(label).toEqual({ kind: 'place', name: 'LaGuardia Airport · Terminal B', locality: null })
  })

  test('names the airport when only its outline is mapped, skipping the pedestrian bridge', () => {
    const label = labelFromPlaces(LGA_STAY, [LGA_ATM, LGA_BRIDGE, LGA_AIRPORT], { duration: FIVE_MIN })
    expect(label).toMatchObject({ name: 'LaGuardia Airport' })
  })

  test('names a stay among the shops of a mall by the mall', () => {
    expect(labelFromPlaces(MALL_STAY, [...MALL_SHOPS, MALL], { duration: 3600 })).toMatchObject({ name: 'Atlantic Terminal Mall' })
  })

  test('names a café alone in an unnamed building by the café', () => {
    expect(labelFromPlaces(CAFE_STAY, [CAFE, CORNER_BUILDING], { duration: FIVE_MIN })).toMatchObject({
      kind: 'place',
      name: 'Little Roo',
    })
  })

  test('names a stay at a station by the station, not its ticket machine', () => {
    expect(labelFromPlaces(STATION_STAY, [TICKET_MACHINE, STATION], { duration: FIVE_MIN })).toMatchObject({ name: 'Jamaica' })
  })

  test('names an unnamed building with nothing in it by its address', () => {
    expect(labelFromPlaces(STAY, [HOUSE, ADDRESS_POINT])).toEqual({ kind: 'address', name: '139 Rogers Avenue', locality: 'Brooklyn' })
  })

  test('never names a stay by a fixture, even alone in its building', () => {
    const atm = point('node/4', 'Chase', 'amenity/atm', { lat: 40.68012, lng: -73.95009 })
    expect(labelFromPlaces(CAFE_STAY, [atm, CORNER_BUILDING])).toMatchObject({ kind: 'address', name: '1 Franklin Avenue' })
  })

  test('picks one of several businesses in a building only for a long stay right at it', () => {
    const deli = point('node/5', 'Corner Deli', 'shop/convenience', { lat: 40.68005, lng: -73.9502 })
    const places = [CAFE, deli, CORNER_BUILDING]
    expect(labelFromPlaces(CAFE_STAY, places, { duration: FIVE_MIN })).toMatchObject({ kind: 'address' })
    expect(labelFromPlaces(CAFE_STAY, places, { duration: 45 * 60 })).toMatchObject({ name: 'Little Roo' })
  })
})

describe('nameAirportStays', () => {
  const stay = (id: string, name: string, coordinate: { lat: number; lng: number }, bookmarkId?: string): LocationHistoryEntry => ({
    type: 'stop',
    id,
    name,
    address: null,
    coordinate,
    startTime: '',
    endTime: '',
    duration: 600,
    bookmarkId,
  })
  const flight: LocationHistoryEntry = {
    type: 'segment',
    id: 'f',
    mode: TravelMode.FLIGHT,
    startTime: '',
    endTime: '',
    duration: 4560,
    distance: 850_000,
    geometry: [
      { lat: 40.7769, lng: -73.874 },
      { lat: 35.214, lng: -80.9431 },
    ],
    flight: { from: { name: 'LaGuardia Airport', code: 'LGA' }, to: { name: 'Charlotte Douglas International Airport', code: 'CLT' } },
  }

  test('names the stays either side of a flight by its airports', () => {
    const entries = [stay('a', 'Kate Spade New York', LGA_STAY), flight, stay('b', 'Hudson', { lat: 35.2145, lng: -80.944 })]
    nameAirportStays(entries)
    expect(entries.map((e) => e.type === 'stop' && e.name)).toEqual([
      'LaGuardia Airport',
      false,
      'Charlotte Douglas International Airport',
    ])
  })

  test('keeps saved places, terminal names, and stays more than a walk away', () => {
    const drive: LocationHistoryEntry = { ...flight, id: 'd', mode: TravelMode.DRIVING, distance: 2_500, flight: undefined }
    const entries = [stay('h', 'Hotel', { lat: 40.77, lng: -73.86 }), drive, stay('a', 'LaGuardia Airport · Terminal B', LGA_STAY), flight, stay('b', 'Home', { lat: 35.2145, lng: -80.944 }, 'bm')]
    nameAirportStays(entries)
    expect(entries.map((e) => e.type === 'stop' && e.name)).toEqual(['Hotel', false, 'LaGuardia Airport · Terminal B', false, 'Home'])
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
