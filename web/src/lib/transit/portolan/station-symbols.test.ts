import { describe, expect, test } from 'vitest'
import {
  isolatedMarkerFeature,
  labelsItsOwnName,
  mergeStopService,
  nearAnyStop,
  onPath,
  parseCatAnchors,
  prepareSymbol,
  serviceAt,
  serviceDimmedBullets,
  shownSymbols,
  stopServiceSignature,
  symbolKey,
  tripLegFor,
  type SymbolView,
} from './station-symbols'

/** Four stops up one avenue, about 1.1 km apart. */
const STOPS: [number, number][] = [[-73.99, 40.75], [-73.99, 40.76], [-73.99, 40.77], [-73.99, 40.78]]

const station = (name: string, at: [number, number], routes: string, extra: Record<string, unknown> = {}) => ({
  type: 'Feature',
  properties: { ftype: 'station', name, routes, labels: routes, route_colors: routes.split(',').map(() => '2850AD').join(','), gtfs_ids: `f-x-nyc:${name}`, ...extra },
  geometry: { type: 'Point', coordinates: at },
})
const marker = (at: [number, number], routes: string, extra: Record<string, unknown> = {}) => ({
  type: 'Feature',
  properties: { ftype: 'marker', routes, route_colors: routes.split(',').map((_, i) => ['FCCC0A', 'FF6319'][i]).join(','), icon: 'dots-FCCC0A@2', nmarkers: 1, ...extra },
  geometry: { type: 'Point', coordinates: at },
})
const cat = (at: [number, number], route: string) => ({
  type: 'Feature',
  properties: { ftype: 'cat', label: route, route, routes: route },
  geometry: { type: 'Point', coordinates: at },
})

const view = (over: Partial<SymbolView> = {}): SymbolView => ({
  isolatedRoute: null,
  isolatedStops: null,
  tripLegs: null,
  drawn: false,
  serviceTime: null,
  classesOff: new Set(),
  stopService: null,
  now: new Date('2026-03-02T15:00:00'),
  ...over,
})
const names = (features: any[]) => features.map(f => f.properties.name ?? f.properties.label)

describe('nearAnyStop', () => {
  test('matches a platform-to-entrance offset but not the next station', () => {
    expect(nearAnyStop([-73.9905, 40.7505], STOPS)).toBe(true)
    expect(nearAnyStop([-73.99, 40.755], STOPS)).toBe(false)
  })
})

describe('onPath', () => {
  test('is everywhere until a running path is known', () => {
    expect(onPath(station('Far', [-73.5, 41], 'A'), null)).toBe(true)
  })

  test('is only at the path\'s own stops once it is', () => {
    expect(onPath(station('On', STOPS[1], 'A'), STOPS.slice(0, 2))).toBe(true)
    expect(onPath(station('Past', STOPS[3], 'A'), STOPS.slice(0, 2))).toBe(false)
    expect(onPath({ properties: {} }, STOPS)).toBe(false)
  })
})

describe('tripLegFor', () => {
  const legs = [{ routes: ['A'], stops: STOPS.slice(0, 3) }, { routes: ['Q', 'f3:2'], stops: [STOPS[3]] }]

  test('finds the leg a station is a stop of, and which of its lines serves it', () => {
    expect(tripLegFor(station('S', STOPS[1], 'C,A'), legs)).toEqual({ routes: ['A'], route: 'A' })
    expect(tripLegFor(station('S', STOPS[3], 'f3:2'), legs)).toEqual({ routes: ['Q', 'f3:2'], route: 'f3:2' })
  })

  test('ignores a station on the line beyond the ride, or on another line at a ridden stop', () => {
    expect(tripLegFor(station('Beyond', STOPS[3], 'A'), legs)).toBeNull()
    expect(tripLegFor(station('Other', STOPS[1], 'C'), legs)).toBeNull()
  })

  test('lets a bullet ride between two stops, but not off a one-stop leg', () => {
    expect(tripLegFor(cat([-73.99, 40.755], 'A'), legs)?.route).toBe('A')
    expect(tripLegFor(cat(STOPS[3], 'Q'), legs)).toBeNull()
  })

  test('belongs to nothing without legs', () => {
    expect(tripLegFor(station('S', STOPS[1], 'A'), null)).toBeNull()
  })
})

describe('stop service', () => {
  test('a later publisher\'s answer for a stop replaces an earlier one\'s', () => {
    const merged = mergeStopService([new Map([['250', new Set(['2'])]]), new Map([['250', new Set(['3'])], ['251', new Set(['4'])]])])
    expect(merged).toEqual(new Map([['250', new Set(['3'])], ['251', new Set(['4'])]]))
    expect(mergeStopService([])).toBeNull()
  })

  test('its signature ignores order', () => {
    const a = new Map([['250', new Set(['3', '2'])], ['251', new Set(['4'])]])
    const b = new Map([['251', new Set(['4'])], ['250', new Set(['2', '3'])]])
    expect(stopServiceSignature(a)).toBe(stopServiceSignature(b))
    expect(stopServiceSignature(null)).toBe('')
  })

  test('is looked up by the feed\'s own stop id, for the station or either platform', () => {
    const service = new Map([['250N', new Set(['3'])]])
    expect(serviceAt(service, { gtfs_ids: 'f-dr5r-nyctsubway:250;f-dr5r-nyctsubway:250N' })).toEqual(new Set(['3']))
    expect(serviceAt(service, { gtfs_ids: 'f-dr5r-nyctsubway:999' })).toBeNull()
    expect(serviceAt(null, { gtfs_ids: 'f-dr5r-nyctsubway:250N' })).toBeNull()
  })
})

describe('serviceDimmedBullets', () => {
  const at = new Date('2026-03-02T15:00:00')
  const hub = station('Hub', STOPS[0], 'A,f3:C,E')

  test('fades the bullets a departure board says are not running, by bare route id', () => {
    const service = new Map([['Hub', new Set(['A', 'C'])]])
    expect(serviceDimmedBullets(hub, at, service, new Set()).properties.brow).toBe('row-blt-2850AD--A|blt-2850AD--f3:C|blt-2850AD--E~')
  })

  test('returns the same feature when there is no board, timetable or label to judge by', () => {
    expect(serviceDimmedBullets(hub, at, null, new Set())).toBe(hub)
    expect(serviceDimmedBullets(hub, null, null, new Set())).toBe(hub)
    const dot = marker(STOPS[0], 'A')
    expect(serviceDimmedBullets(dot, at, new Map([['x', new Set(['A'])]]), new Set())).toBe(dot)
  })

  test('falls back to the timetable mask where no board has answered', () => {
    const awake = 'f'.repeat(42)
    const asleep = '0'.repeat(42)
    const timed = station('Timed', STOPS[0], 'A,C', { acts: `${awake};${asleep}` })
    expect(serviceDimmedBullets(timed, at, null, new Set()).properties.brow).toBe('row-blt-2850AD--A|blt-2850AD--C~')
  })
})

describe('isolatedMarkerFeature', () => {
  test('redraws a marker as one dot in the isolated route\'s colour, on the centreline', () => {
    expect(isolatedMarkerFeature(marker(STOPS[0], 'Q,B'), 'B').properties.icon).toBe('dots-FF6319@0')
  })

  test('leaves stations, other routes\' markers and unknown colours as they are', () => {
    const s = station('S', STOPS[0], 'Q')
    expect(isolatedMarkerFeature(s, 'Q')).toBe(s)
    const other = marker(STOPS[0], 'Q')
    expect(isolatedMarkerFeature(other, 'B')).toBe(other)
    const colourless = marker(STOPS[0], 'Q', { route_colors: '' })
    expect(isolatedMarkerFeature(colourless, 'Q')).toBe(colourless)
  })
})

describe('hydrating tile symbols', () => {
  test('a bullet is identified by its anchor, a station by its name and routes', () => {
    const f = { geometry: { coordinates: [1, 2] } }
    expect(symbolKey('cat', f, { route: 'A', band: 14, label: 'A', vec: '[1,2]' })).toBe('1,2|A|14|A|[1,2]')
    expect(symbolKey('stations', f, { name: 'Canal St', routes: 'A,C' })).toBe('stations|1,2|Canal St|A,C')
  })

  test('decodes anchor offsets and rejects ones it cannot read', () => {
    const p = { vec: '[1,2]', veclo: '[0,1]' }
    expect(parseCatAnchors(p)).toBe(true)
    expect(p).toEqual({ vec: [1, 2], veclo: [0, 1] })
    expect(parseCatAnchors({ vec: 'nope' })).toBe(false)
  })

  test('only stations and a complex\'s markers letter a name', () => {
    expect(labelsItsOwnName({ ftype: 'station' })).toBe(true)
    expect(labelsItsOwnName({ ftype: 'marker', nmarkers: 2 })).toBe(true)
    expect(labelsItsOwnName({ ftype: 'marker', nmarkers: 1 })).toBe(false)
    expect(labelsItsOwnName({ ftype: 'cat' })).toBe(false)
  })
})

describe('prepareSymbol', () => {
  const rows = (name: string) => name.split(' ').length

  test('gives a bullet the aligned route lists a station has', () => {
    const p: any = { ftype: 'cat', route: 'A', mode: 'metro' }
    prepareSymbol(p, rows)
    expect(p).toMatchObject({ routes: 'A', modes: 'metro' })
  })

  test('gives a station its bullet strip and wrap count', () => {
    const p: any = { ...station('Times Sq 42 St', STOPS[0], 'A,C').properties }
    prepareSymbol(p, rows)
    expect(p).toMatchObject({ brow: 'row-blt-2850AD--A|blt-2850AD--C', nrows: 4 })
  })

  test('draws a marker as dots, or as a pill when its lines fill the bundle', () => {
    const dots: any = { ftype: 'marker', dots: 'FCCC0A@2', nmarkers: 1 }
    const pill: any = { ftype: 'marker', span_px: 14, nmarkers: 1 }
    prepareSymbol(dots, rows)
    prepareSymbol(pill, rows)
    expect(dots.icon).toBe('dots-FCCC0A@2')
    expect(pill.icon).toBe('pill-14')
    expect(dots.nrows).toBeUndefined()
  })

  test('letters a complex\'s marker with its own corridor', () => {
    const p: any = { ...marker(STOPS[0], 'Q').properties, name: 'Fulton St', labels: 'Q', nmarkers: 3 }
    prepareSymbol(p, rows)
    expect(p).toMatchObject({ brow: 'row-blt-FCCC0A--Q', nrows: 2 })
  })
})

describe('shownSymbols', () => {
  const symbols = [
    station('A1', STOPS[0], 'A,C'),
    station('A2', STOPS[1], 'A'),
    station('Q1', STOPS[3], 'Q'),
    marker(STOPS[0], 'A,C'),
    cat([-73.99, 40.755], 'A'),
  ]

  test('shows the whole network by default', () => {
    expect(shownSymbols(symbols, view())).toHaveLength(5)
  })

  test('narrows to the isolated route and redraws its markers in its colour', () => {
    const shown = shownSymbols(symbols, view({ isolatedRoute: 'A' }))
    expect(names(shown)).toEqual(['A1', 'A2', undefined, 'A'])
    expect(shown[2].properties.icon).toBe('dots-FCCC0A@0')
  })

  test('narrows further to the running path when one is known', () => {
    const shown = shownSymbols(symbols, view({ isolatedRoute: 'A', isolatedStops: [STOPS[1]] }))
    expect(names(shown)).toEqual(['A2'])
  })

  test('narrows to an itinerary\'s legs', () => {
    const shown = shownSymbols(symbols, view({ tripLegs: [{ routes: ['Q'], stops: [STOPS[3]] }] }))
    expect(names(shown)).toEqual(['Q1'])
  })

  test('takes the tiles\' stations off the map while a drawn route is on it', () => {
    expect(shownSymbols(symbols, view({ drawn: true }))).toEqual([])
  })

  test('hides stations whose every line is in a class switched off', () => {
    const bus = station('Bus stop', STOPS[2], 'M15', { modes: 'bus' })
    expect(names(shownSymbols([bus, symbols[1]], view({ classesOff: new Set(['bus']) })))).toEqual(['A2'])
  })

  test('fades bullets from a departure board in every view', () => {
    const stopService = new Map([['A1', new Set(['A'])]])
    expect(shownSymbols(symbols, view({ stopService }))[0].properties.brow).toBe('row-blt-2850AD--A|blt-2850AD--C~')
  })
})
