import { along, boundsOf, metresPerUnit } from '@/lib/map-decks/deck-geometry'
import { type DeckSurface, type Point } from '@/lib/map-decks/deck.types'

/** A straight two-point road deck with its drawn top; `half` metres each side. */
export function testSurface(points: [Point, Point], z: [number, number], ground: number[] = z.map(v => v - 8), half = 6, extra: Partial<DeckSurface> = {}): DeckSurface {
  const [a, b] = points
  const reach = half / metresPerUnit(a[1]) / Math.hypot(b[0] - a[0], b[1] - a[1])
  const left: Point = [-(b[1] - a[1]) * reach, (b[0] - a[0]) * reach]
  const side = (p: Point, sign: number): Point => [p[0] + sign * left[0], p[1] + sign * left[1]]
  const edges: [Point[], Point[]] = [[side(a, 1), side(b, 1)], [side(a, -1), side(b, -1)]]
  const tops = [[[...edges[0][0], z[0]], [...edges[1][0], z[0]], [...edges[1][1], z[1]], [...edges[0][1], z[1]]]] as DeckSurface['tops']
  return { points, z, d: along(points), width: 2 * half + 1, bounds: boundsOf(points, half + 1), ground, kind: 'road', edges, tops, ...extra }
}
