import { STREET_FLAGS, type StreetsPackage, type TimetablePackage } from '@/types/offline-package.types'

export const F = STREET_FLAGS

export const BOTH = F.FOOT | F.BIKE

/** A street package from plain nodes and edges, encoded the way Barrelman sends it. */
export function streets(nodes: [number, number][], edges: [number, number, number, string?][]): StreetsPackage {
  const names: string[] = []
  const encoded: number[] = []
  let [px, py] = [0, 0]
  for (const [lng, lat] of nodes) {
    const [x, y] = [Math.round(lng * 1e6), Math.round(lat * 1e6)]
    encoded.push(x - px, y - py)
    ;[px, py] = [x, y]
  }
  const flat = edges.flatMap(([from, to, flags, name]) => {
    const [a, b] = [nodes[from], nodes[to]]
    const metres = Math.hypot((b[0] - a[0]) * 84_000, (b[1] - a[1]) * 111_000)
    let nameIndex = -1
    if (name) nameIndex = names.includes(name) ? names.indexOf(name) : names.push(name) - 1
    return [from, to, Math.round(metres * 10), flags, nameIndex, 0]
  })
  return { version: 1, bounds: [-1, -1, 1, 1], generatedAt: '', nodes: encoded, edges: flat, shapes: [], names }
}

// A plus-shaped block: west–east on Main St, a turn north onto Oak Ave at the middle.
export const D = 0.001

export const plus = streets(
  [[0, 0], [D, 0], [2 * D, 0], [D, D]],
  [
    [0, 1, BOTH, 'Main St'],
    [1, 2, BOTH, 'Main St'],
    [1, 3, F.FOOT | F.BIKE | F.BIKE_BACKWARD_ONLY, 'Oak Ave'],
  ],
)

export const ZONE = 'America/New_York'

export const T = (h: number, m = 0) => h * 3600 + m * 60

export const delta = (times: number[]) => times.map((t, i) => (i ? t - times[i - 1] : t))

/** Two lines meeting at stop 1: the A from stop 0, the B on to stop 2; plus a weekend-only C straight through. */
export const timetablePkg: TimetablePackage = {
  version: 1,
  bounds: [-1, -1, 1, 1],
  generatedAt: '',
  startDate: '20261123',
  days: 2,
  feeds: [{ id: 'f', timezone: ZONE }],
  stops: [
    { feed: 0, stopId: 's0', name: 'West', lng: 0, lat: 0 },
    { feed: 0, stopId: 's1', name: 'Middle', lng: D, lat: 0 },
    { feed: 0, stopId: 's2', name: 'East', lng: 2 * D, lat: 0 },
  ],
  routes: [
    { feed: 0, routeId: 'A', shortName: 'A', longName: '', type: 1, color: '0039A6' },
    { feed: 0, routeId: 'B', shortName: 'B', longName: '', type: 3 },
    { feed: 0, routeId: 'C', shortName: 'C', longName: '', type: 3 },
  ],
  patterns: [
    { route: 0, headsign: 'Middle', stops: [0, 1] },
    { route: 1, headsign: 'East', stops: [1, 2] },
    { route: 2, headsign: 'East', stops: [0, 2] },
  ],
  trips: [
    { pattern: 0, tripId: 'a1', days: 0b11, times: delta([T(9), T(9), T(9, 10), T(9, 10)]) },
    { pattern: 1, tripId: 'b1', days: 0b11, times: delta([T(9, 5), T(9, 5), T(9, 20), T(9, 20)]) },
    { pattern: 1, tripId: 'b2', days: 0b11, times: delta([T(9, 15), T(9, 15), T(9, 30), T(9, 30)]) },
    { pattern: 2, tripId: 'c1', days: 0b10, times: delta([T(9), T(9), T(9, 12), T(9, 12)]) },
  ],
  transfers: [],
}
