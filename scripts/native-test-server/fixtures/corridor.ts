import {
  MAXSPEED_SHIFT,
  OFFLINE_PACKAGE_VERSION,
  ROAD_CLASS,
  ROAD_CLASS_SHIFT,
  STREET_FLAGS,
  STREET_RESTRICTION_KIND,
  type PackageBounds,
  type StreetsPackage,
} from '../../../server/src/types/offline-package.types'

/**
 * North Davidson Street straight from NoDa towards uptown (the route), with a
 * one-way turn off it onto East 35th Street that Yadkin Avenue brings back to
 * the main road at East 32nd Street, and no left turn onto East 34th Street.
 */
export const CORRIDOR_NODES: [number, number][] = [
  [-80.8107, 35.2474],
  [-80.813733, 35.2447],
  [-80.816767, 35.242],
  [-80.8198, 35.2393],
  [-80.814945, 35.24562],
  [-80.821012, 35.24022],
  [-80.815555, 35.24108],
]
const YADKIN_SHAPE: [number, number] = [-80.819495, 35.24157]

const road = (roadClass: number, maxspeedKmh = 0) =>
  STREET_FLAGS.CAR | (roadClass << ROAD_CLASS_SHIFT) | (maxspeedKmh << MAXSPEED_SHIFT)
const DAVIDSON = road(ROAD_CLASS.SECONDARY, 56)
const RESIDENTIAL = road(ROAD_CLASS.RESIDENTIAL)

const CORRIDOR_EDGES: { from: number; to: number; name: string; flags: number; shape?: [number, number][] }[] = [
  { from: 0, to: 1, name: 'North Davidson Street', flags: DAVIDSON },
  { from: 1, to: 2, name: 'North Davidson Street', flags: DAVIDSON },
  { from: 2, to: 3, name: 'North Davidson Street', flags: DAVIDSON },
  { from: 1, to: 4, name: 'East 35th Street', flags: RESIDENTIAL | STREET_FLAGS.CAR_FORWARD_ONLY },
  { from: 4, to: 5, name: 'Yadkin Avenue', flags: road(ROAD_CLASS.RESIDENTIAL, 40), shape: [YADKIN_SHAPE] },
  { from: 5, to: 3, name: 'East 32nd Street', flags: RESIDENTIAL },
  { from: 2, to: 6, name: 'East 34th Street', flags: RESIDENTIAL },
]

/** Davidson from 35th to 34th, then left onto 34th. */
const CORRIDOR_RESTRICTIONS = [1, 6, STREET_RESTRICTION_KIND.NO]

const metres = ([lng1, lat1]: [number, number], [lng2, lat2]: [number, number]) =>
  Math.hypot((lng2 - lng1) * 111_320 * Math.cos((lat1 * Math.PI) / 180), (lat2 - lat1) * 110_574)
const e6 = (v: number) => Math.round(v * 1e6)

function bounds(): PackageBounds {
  const lngs = CORRIDOR_NODES.map(([lng]) => lng)
  const lats = CORRIDOR_NODES.map(([, lat]) => lat)
  return [Math.min(...lngs) - 0.01, Math.min(...lats) - 0.01, Math.max(...lngs) + 0.01, Math.max(...lats) + 0.01]
}

/** The same small driving graph for any route, as `POST /offline/corridor` returns it. */
export function corridorPackage(): StreetsPackage {
  const names: string[] = []
  const nameIndex = (name: string) => (names.includes(name) ? names.indexOf(name) : names.push(name) - 1)
  const scaled = CORRIDOR_NODES.map(([lng, lat]) => [e6(lng), e6(lat)])
  const nodes = scaled.flatMap(([x, y], i) => (i ? [x - scaled[i - 1][0], y - scaled[i - 1][1]] : [x, y]))
  const edges: number[] = []
  const shapes: number[] = []
  for (const { from, to, name, flags, shape = [] } of CORRIDOR_EDGES) {
    const points = [CORRIDOR_NODES[from], ...shape, CORRIDOR_NODES[to]]
    const length = points.slice(1).reduce((sum, p, i) => sum + metres(points[i], p), 0)
    edges.push(from, to, Math.round(length * 10), flags, nameIndex(name), shape.length)
    for (let i = 1; i <= shape.length; i++) {
      shapes.push(e6(points[i][0]) - e6(points[i - 1][0]), e6(points[i][1]) - e6(points[i - 1][1]))
    }
  }
  return {
    version: OFFLINE_PACKAGE_VERSION,
    bounds: bounds(),
    generatedAt: new Date().toISOString(),
    nodes,
    edges,
    shapes,
    names,
    profile: 'driving',
    restrictions: CORRIDOR_RESTRICTIONS,
  }
}
