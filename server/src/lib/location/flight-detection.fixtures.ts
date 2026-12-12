// A morning flight from LaGuardia to Charlotte, and an Acela run from New York to Boston.

import { metersBetween } from '../geo/distance'
import { TravelMode } from '../../types/unified-routing.types'
import type { LocationHistorySegment, LocationTracePoint } from '../../types/location-history.types'

const at = (hhmm: string) => Date.parse(`2026-12-12T${hhmm}:00-05:00`)
const fix = (lat: number, lng: number, hhmm: string): LocationTracePoint => ({ lat, lng, time: at(hhmm) })

export const LGA = { lat: 40.7769, lng: -73.874 }
export const CLT = { lat: 35.214, lng: -80.9431 }

/** Driving to LaGuardia, airplane mode from boarding to landing, then a ride into Uptown. */
export const NYC_TO_CLT: LocationTracePoint[] = [
  fix(40.6762, -73.953, '06:30'),
  fix(40.6941, -73.9301, '06:40'),
  fix(40.7347, -73.9002, '06:52'),
  fix(40.7612, -73.8803, '07:05'),
  fix(LGA.lat, LGA.lng, '07:20'),
  fix(40.7772, -73.8726, '08:05'),
  fix(35.2151, -80.9448, '10:15'),
  fix(CLT.lat, CLT.lng, '10:32'),
  fix(35.2205, -80.89, '10:48'),
  fix(35.2271, -80.8431, '11:02'),
]

export function trip(trace: LocationTracePoint[], mode = TravelMode.DRIVING): LocationHistorySegment {
  const start = trace[0].time!
  const end = trace[trace.length - 1].time!
  return {
    type: 'segment',
    id: 'dawarich-track-9',
    mode,
    startTime: new Date(start).toISOString(),
    endTime: new Date(end).toISOString(),
    duration: (end - start) / 1000,
    distance: 900_000,
    geometry: trace.map(({ lat, lng }) => ({ lat, lng })),
    fromStopId: 'dawarich-visit-1',
    toStopId: 'dawarich-visit-2',
  }
}

const PENN = { lat: 40.7506, lng: -73.9935 }
const SOUTH_STATION = { lat: 42.3523, lng: -71.0552 }

/**
 * Penn Station to South Station: a fix a minute at up to 240 km/h, with a ten-minute
 * gap through a cutting at 200 km/h, and slow running at either end.
 */
export function acela(): LocationTracePoint[] {
  const total = metersBetween(PENN, SOUTH_STATION)
  const speedsKmh = [60, 120, 200, 240, 240, 240, 200, 240, 240, 160, 240, 240, 200, 120, 60]
  const points: LocationTracePoint[] = []
  let meters = 0
  let time = at('07:00')
  const place = (d: number) => {
    const f = Math.min(1, d / total)
    return { lat: PENN.lat + (SOUTH_STATION.lat - PENN.lat) * f, lng: PENN.lng + (SOUTH_STATION.lng - PENN.lng) * f }
  }
  points.push({ ...place(0), time })
  for (let minute = 0; meters < total; minute++) {
    const kmh = speedsKmh[Math.min(speedsKmh.length - 1, Math.floor((minute / 120) * speedsKmh.length))]
    const gap = minute === 60 ? 10 : 1
    const speed = gap > 1 ? 200 : kmh
    meters += (speed / 3.6) * 60 * gap
    time += 60_000 * gap
    points.push({ ...place(meters), time })
  }
  return points
}
