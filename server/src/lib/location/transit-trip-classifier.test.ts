import { describe, expect, test } from 'bun:test'
import {
  classifyTransitTrip,
  isTransitCandidate,
  serviceWeekShift,
  shiftItinerary,
  thinTrace,
} from './transit-trip-classifier'
import { flatMeters } from '../geo/flat-distance'
import { TravelMode } from '../../types/unified-routing.types'
import type { TransitItinerary, TransitLeg } from '../../types/integration/transit-routing.types'
import type { LocationHistorySegment, LocationTracePoint } from '../../types/location-history.types'

type Stop = { name?: string; lat: number; lng: number }

const at = (hhmmss: string) => Date.parse(`2026-12-11T${hhmmss}-05:00`)
const iso = (ms: number) => new Date(ms).toISOString()

// Brooklyn, Fri Dec 11: E&M near Franklin Av, the 2 to Atlantic Av–Barclays Ctr, the R to 25 St.
const EM = { lat: 40.6694, lng: -73.9553 }
const FRANKLIN = { name: 'Franklin Av-Medgar Evers College', lat: 40.6707, lng: -73.958 }
const MUSEUM = { name: 'Eastern Pkwy-Brooklyn Museum', lat: 40.672, lng: -73.9643 }
const GAP = { name: 'Grand Army Plaza', lat: 40.6752, lng: -73.9709 }
const BERGEN = { name: 'Bergen St', lat: 40.6809, lng: -73.975 }
const ATLANTIC_2 = { name: 'Atlantic Av-Barclays Ctr', lat: 40.6843, lng: -73.9773 }
const ATLANTIC_R = { name: 'Atlantic Av-Barclays Ctr', lat: 40.6838, lng: -73.9787 }
const UNION = { name: 'Union St', lat: 40.6773, lng: -73.9831 }
const NINTH = { name: '4 Av-9 St', lat: 40.6706, lng: -73.9881 }
const PROSPECT = { name: 'Prospect Av', lat: 40.6655, lng: -73.9929 }
const ST25 = { name: '25 St', lat: 40.6604, lng: -73.998 }
const GREEN_WOOD = { lat: 40.6589, lng: -73.9957 }

function leg(
  mode: string,
  stops: Stop[],
  start: number,
  end: number,
  line?: { name: string; color: string; textColor: string },
): TransitLeg {
  const from = stops[0]
  const to = stops[stops.length - 1]
  return {
    mode,
    transitLeg: mode !== 'WALK',
    from: { name: '', ...from },
    to: { name: '', ...to },
    startTime: iso(start),
    endTime: iso(end),
    duration: (end - start) / 1000,
    distance: 0,
    geometry: { type: 'LineString', coordinates: stops.map((s) => [s.lng, s.lat]) },
    intermediateStops: stops.slice(1, -1).map((s) => ({ name: '', ...s })),
    routeShortName: line?.name,
    routeColor: line?.color,
    routeTextColor: line?.textColor,
  } as TransitLeg
}

function itinerary(legs: TransitLeg[]): TransitItinerary {
  return {
    duration: 0,
    startTime: legs[0].startTime,
    endTime: legs[legs.length - 1].endTime,
    walkTime: 0,
    transitTime: 0,
    waitingTime: 0,
    walkDistance: 0,
    transfers: 0,
    legs,
  }
}

/** Fixes every `stepS` seconds along `path` at `mps`, from `start`. */
function move(path: { lat: number; lng: number }[], start: number, mps: number, stepS: number): LocationTracePoint[] {
  const out: LocationTracePoint[] = [{ ...path[0], time: start }]
  let t = start
  for (let i = 1; i < path.length; i++) {
    const a = path[i - 1]
    const b = path[i]
    const d = flatMeters(a, b)
    const n = Math.max(1, Math.round(d / (mps * stepS)))
    for (let k = 1; k <= n; k++) {
      t += ((d / n) / mps) * 1000
      out.push({ lat: a.lat + ((b.lat - a.lat) * k) / n, lng: a.lng + ((b.lng - a.lng) * k) / n, time: Math.round(t) })
    }
  }
  return out
}

function wait(p: { lat: number; lng: number }, start: number, seconds: number, stepS = 5): LocationTracePoint[] {
  const out: LocationTracePoint[] = []
  for (let s = stepS; s <= seconds; s += stepS) out.push({ lat: p.lat, lng: p.lng, time: start + s * 1000 })
  return out
}

const last = (trace: LocationTracePoint[]) => trace[trace.length - 1].time!

const R = { name: 'R', color: 'FCCC0A', textColor: '000000' }
const TWO = { name: '2', color: 'EE352E', textColor: 'FFFFFF' }

const subwayItinerary = itinerary([
  leg('WALK', [EM, FRANKLIN], at('16:33:00'), at('16:37:00')),
  leg('SUBWAY', [FRANKLIN, MUSEUM, GAP, BERGEN, ATLANTIC_2], at('16:38:30'), at('16:46:00'), TWO),
  leg('WALK', [ATLANTIC_2, ATLANTIC_R], at('16:46:00'), at('16:49:00')),
  leg('SUBWAY', [ATLANTIC_R, UNION, NINTH, PROSPECT, ST25], at('16:50:00'), at('16:57:30'), R),
  leg('WALK', [ST25, GREEN_WOOD], at('16:57:30'), at('17:01:00')),
])

// A Q-and-R ride that leaves too late to be the one taken.
const laterItinerary = itinerary([
  leg('WALK', [EM, FRANKLIN], at('16:45:00'), at('16:49:00')),
  leg('SUBWAY', [FRANKLIN, ATLANTIC_2], at('16:50:00'), at('16:58:00'), TWO),
  leg('SUBWAY', [ATLANTIC_R, ST25], at('17:00:00'), at('17:08:00'), R),
  leg('WALK', [ST25, GREEN_WOOD], at('17:08:00'), at('17:12:00')),
])

/** No fixes underground: one at the transfer mezzanine, then 25 St. */
function subwayTrace(): LocationTracePoint[] {
  const walkIn = move([EM, FRANKLIN], at('16:33:00'), 1.3, 10)
  const platform = wait(FRANKLIN, last(walkIn), 60, 20)
  const transfer = [{ ...ATLANTIC_2, time: at('16:47:00') }, { ...ATLANTIC_R, time: at('16:49:30') }]
  const walkOut = move([ST25, GREEN_WOOD], at('16:58:00'), 1.3, 10)
  return [...walkIn, ...platform, ...transfer, ...walkOut]
}

const subwaySegment = { startTime: at('16:33:00'), endTime: at('17:01:00') }

describe('the R ride that read as a drive', () => {
  test('is a transit ride on the 2 and the R, Franklin Av to 25 St', () => {
    const match = classifyTransitTrip({
      ...subwaySegment,
      trace: subwayTrace(),
      itineraries: [laterItinerary, subwayItinerary],
    })
    expect(match).not.toBeNull()
    expect(match!.legs.map((l) => l.line.name)).toEqual(['2', 'R'])
    expect(match!.legs[1]).toMatchObject({
      from: { name: 'Atlantic Av-Barclays Ctr' },
      to: { name: '25 St' },
      line: { color: 'FCCC0A', textColor: '000000', routeType: 'subway' },
    })
    expect(match!.signals.gaps).toBeGreaterThan(0)
    expect(match!.signals.walkIn).toBe(true)
    expect(match!.signals.walkOut).toBe(true)
    expect(match!.score).toBeGreaterThanOrEqual(5)
  })

  test('snaps the ride to the route shapes between the walks', () => {
    const trace = subwayTrace()
    const match = classifyTransitTrip({ ...subwaySegment, trace, itineraries: [subwayItinerary] })!
    expect(match.geometry[0]).toEqual({ lat: EM.lat, lng: EM.lng })
    expect(match.geometry).toContainEqual({ lat: UNION.lat, lng: UNION.lng })
    expect(match.geometry).toContainEqual({ lat: GAP.lat, lng: GAP.lng })
    expect(match.geometry[match.geometry.length - 1]).toEqual({ lat: GREEN_WOOD.lat, lng: GREEN_WOOD.lng })
  })

  test('is still found from the track shape alone, without times', () => {
    const trace = subwayTrace().map(({ lat, lng }) => ({ lat, lng }))
    const match = classifyTransitTrip({ ...subwaySegment, trace, itineraries: [subwayItinerary] })
    expect(match?.legs.map((l) => l.line.name)).toEqual(['2', 'R'])
  })

  test('is not explained by a ride that leaves after the trip began moving', () => {
    expect(
      classifyTransitTrip({ ...subwaySegment, trace: subwayTrace(), itineraries: [laterItinerary] }),
    ).toBeNull()
  })

  test('needs the timetable: no itinerary, no relabel', () => {
    expect(classifyTransitTrip({ ...subwaySegment, trace: subwayTrace(), itineraries: [] })).toBeNull()
  })
})

describe('a car on the streets above the subway', () => {
  // Flatbush Av and 4 Av run over the 2 and the R; fixes every 5 s with one red light at Union St.
  const route = [FRANKLIN, MUSEUM, GAP, BERGEN, ATLANTIC_2, ATLANTIC_R, UNION, NINTH, PROSPECT, ST25]
  function carTrace(): LocationTracePoint[] {
    const toUnion = move([EM, ...route.slice(0, 7)], at('16:37:30'), 5, 5)
    const light = wait(UNION, last(toUnion), 30)
    const rest = move([UNION, NINTH, PROSPECT, ST25, GREEN_WOOD], last(light), 5, 5)
    return [...toUnion, ...light, ...rest]
  }

  test('keeps its mode even when a ride fits its times exactly', () => {
    const trace = carTrace()
    expect(
      classifyTransitTrip({ startTime: trace[0].time!, endTime: last(trace), trace, itineraries: [subwayItinerary] }),
    ).toBeNull()
  })

  test('keeps its mode from the track shape alone', () => {
    const trace = carTrace().map(({ lat, lng }) => ({ lat, lng }))
    expect(
      classifyTransitTrip({ startTime: at('16:33:00'), endTime: at('17:01:00'), trace, itineraries: [subwayItinerary] }),
    ).toBeNull()
  })

  test('keeps its mode when sparse fixes leave long jumps between stations', () => {
    const trace = [EM, GAP, ATLANTIC_R, NINTH, GREEN_WOOD].map((p, i) => ({ ...p, time: at('16:33:00') + i * 7 * 60_000 }))
    expect(
      classifyTransitTrip({ startTime: at('16:33:00'), endTime: at('17:01:00'), trace, itineraries: [subwayItinerary] }),
    ).toBeNull()
  })
})

describe('a bus up 5 Av', () => {
  const stops: Stop[] = Array.from({ length: 9 }, (_, i) => ({
    name: `5 Av/${i}`,
    lat: 40.6604 + i * 0.0025,
    lng: -73.993 + i * 0.0016,
  }))
  const home = { lat: 40.6585, lng: -73.9915 }
  const office = { lat: 40.6826, lng: -73.9775 }
  const B63 = { name: 'B63', color: '00AEEF', textColor: 'FFFFFF' }

  const busItinerary = itinerary([
    leg('WALK', [home, stops[0]], at('08:00:00'), at('08:03:00')),
    leg('BUS', stops, at('08:05:00'), at('08:19:00'), B63),
    leg('WALK', [stops[8], office], at('08:19:00'), at('08:22:00')),
  ])

  /** A run along the stops, pausing `dwellS` at each one in `pauseAt`. */
  function run(start: number, mps: number, dwellS: number, pauseAt: (i: number) => boolean) {
    const out: LocationTracePoint[] = []
    let t = start
    stops.forEach((stop, i) => {
      if (i > 0) {
        const hop = move([stops[i - 1], stop], t, mps, 5).slice(1)
        out.push(...hop)
        t = last(out)
      } else {
        out.push({ ...stop, time: t })
      }
      if (pauseAt(i)) {
        out.push(...wait(stop, t, dwellS))
        t = last(out)
      }
    })
    return out
  }

  test('is a ride on the B63', () => {
    const walkIn = move([home, stops[0]], at('08:00:00'), 1.3, 10)
    const ride = run(at('08:05:00'), 5, 25, (i) => i > 0 && i < 8)
    const walkOut = move([stops[8], office], last(ride) + 5_000, 1.3, 10)
    const trace = [...walkIn, ...wait(stops[0], last(walkIn), 90), ...ride, ...walkOut]
    const match = classifyTransitTrip({
      startTime: at('08:00:00'),
      endTime: last(trace),
      trace,
      itineraries: [busItinerary],
    })
    expect(match?.legs.map((l) => l.line)).toEqual([
      { name: 'B63', color: '00AEEF', textColor: 'FFFFFF', routeType: 'bus' },
    ])
    expect(match!.signals.dwellRatio).toBeGreaterThanOrEqual(0.5)
  })

  test('a car along the bus route, stopping at two lights, keeps its mode', () => {
    const trace = run(at('08:04:00'), 3, 20, (i) => i === 3 || i === 6)
    const match = classifyTransitTrip({
      startTime: trace[0].time!,
      endTime: last(trace),
      trace,
      itineraries: [busItinerary],
    })
    expect(match).toBeNull()
  })

  test('a car that also parks a walk away from each end keeps its mode', () => {
    const walkIn = move([home, stops[0]], at('08:00:00'), 1.3, 10)
    const drive = run(last(walkIn) + 5_000, 3, 20, (i) => i === 3 || i === 6)
    const walkOut = move([stops[8], office], last(drive) + 5_000, 1.3, 10)
    const trace = [...walkIn, ...drive, ...walkOut]
    expect(
      classifyTransitTrip({ startTime: trace[0].time!, endTime: last(trace), trace, itineraries: [busItinerary] }),
    ).toBeNull()
  })

  test('a bike along the bus route keeps its mode', () => {
    const trace = run(at('08:04:00'), 3, 0, () => false)
    expect(
      classifyTransitTrip({ startTime: trace[0].time!, endTime: last(trace), trace, itineraries: [busItinerary] }),
    ).toBeNull()
  })
})

describe('isTransitCandidate', () => {
  const segment = (mode: TravelMode, distance: number, duration: number) =>
    ({ type: 'segment', id: 's', mode, distance, duration, startTime: '', endTime: '', geometry: [] }) as LocationHistorySegment

  test('checks drives and transit', () => {
    expect(isTransitCandidate(segment(TravelMode.DRIVING, 11_000, 1680))).toBe(true)
    expect(isTransitCandidate(segment(TravelMode.TRANSIT, 3_000, 600))).toBe(true)
  })

  test('checks a "walk" too fast to be one', () => {
    expect(isTransitCandidate(segment(TravelMode.WALKING, 6_000, 900))).toBe(true)
  })

  test('takes walks and bike rides at their word', () => {
    expect(isTransitCandidate(segment(TravelMode.WALKING, 2_000, 1500))).toBe(false)
    expect(isTransitCandidate(segment(TravelMode.CYCLING, 14_500, 3540))).toBe(false)
  })

  test('skips trips too short to have been a ride', () => {
    expect(isTransitCandidate(segment(TravelMode.DRIVING, 500, 600))).toBe(false)
    expect(isTransitCandidate(segment(TravelMode.DRIVING, 2_000, 120))).toBe(false)
  })
})

describe('Dawarich already called it transit', () => {
  test('a fitting ride on the path adds the lines without mode evidence', () => {
    const trace = move([EM, FRANKLIN, MUSEUM, GAP, BERGEN, ATLANTIC_R, UNION, NINTH, PROSPECT, ST25, GREEN_WOOD], at('16:33:00'), 7, 10)
    const input = { ...subwaySegment, trace, itineraries: [subwayItinerary] }
    expect(classifyTransitTrip(input)).toBeNull()
    expect(classifyTransitTrip({ ...input, alreadyTransit: true })?.legs).toHaveLength(2)
  })
})

describe('serviceWeekShift', () => {
  test('asks about recent trips as they were', () => {
    expect(serviceWeekShift(at('16:33:00'), at('20:00:00'))).toBe(0)
  })

  test('moves an old trip forward by whole weeks to on or after now', () => {
    const now = at('20:00:00') + 30 * 86_400_000
    const shift = serviceWeekShift(at('16:33:00'), now)
    expect(shift % (7 * 86_400_000)).toBe(0)
    expect(at('16:33:00') + shift).toBeGreaterThanOrEqual(now)
    expect(at('16:33:00') + shift - now).toBeLessThan(7 * 86_400_000)
  })

  test('shiftItinerary moves every time back', () => {
    const week = 7 * 86_400_000
    const shifted = shiftItinerary(
      itinerary([leg('SUBWAY', [ATLANTIC_R, UNION, ST25], at('16:50:00') + week, at('16:57:00') + week, R)]),
      week,
    )
    expect(shifted.legs[0].startTime).toBe(iso(at('16:50:00')))
    expect(shifted.endTime).toBe(iso(at('16:57:00')))
  })
})

describe('thinTrace', () => {
  test('keeps short traces whole and thins long ones to the cap, ending on the last fix', () => {
    const trace = Array.from({ length: 1801 }, (_, i) => ({ lat: 40 + i * 1e-5, lng: -74, time: i * 1000 }))
    expect(thinTrace(trace.slice(0, 600))).toHaveLength(600)
    const thinned = thinTrace(trace)
    expect(thinned.length).toBeLessThanOrEqual(601)
    expect(thinned[thinned.length - 1]).toBe(trace[1800])
  })

  test('the subway ride is still found after thinning a 1 Hz trace', () => {
    const dense = subwayTrace().flatMap((p, i, all) => {
      const next = all[i + 1]
      if (!next || flatMeters(p, next) > 200) return [p]
      return Array.from({ length: 10 }, (_, k) => ({
        lat: p.lat + ((next.lat - p.lat) * k) / 10,
        lng: p.lng + ((next.lng - p.lng) * k) / 10,
        time: p.time! + ((next.time! - p.time!) * k) / 10,
      }))
    })
    const match = classifyTransitTrip({ ...subwaySegment, trace: thinTrace(dense, 60), itineraries: [subwayItinerary] })
    expect(match?.legs.map((l) => l.line.name)).toEqual(['2', 'R'])
  })
})
