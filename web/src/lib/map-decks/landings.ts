/**
 * Where decks come down to their road. A deck's end, and the road the bake
 * lays on past it, sit on the terrain source's own ground; the map's coarse
 * terrain mesh sags away from that on an embankment, so these areas are drawn
 * from finer terrain, which holds it.
 */
import { boundsOf, type Bounds, type Chain, type DeckSurface } from './decks'

/** Metres over the baked ground a deck still counts as on it. */
export const AT_GRADE = 1.5
/** Metres of road past an end, and off to each side, the bake lays on the ground. */
const PAST_END = 20
const BESIDE = 4

/** Each at-grade end of these road decks, with the ground the bake lays around it, keyed by where it lies. */
export function landings(stands: Array<{ chain: Chain; surface: DeckSurface }>): Map<string, Bounds> {
  const out = new Map<string, Bounds>()
  for (const { chain, surface } of stands) {
    const { points, z, ground } = surface
    if (chain.kind !== 'road' || !ground || ground.length !== points.length || points.length < 2) continue
    for (const end of [0, points.length - 1]) {
      if (Math.abs(z[end] - ground[end]) > AT_GRADE) continue
      out.set(`${points[end][0]},${points[end][1]}`, boundsOf([points[end]], PAST_END + Math.max(...chain.edges) + BESIDE))
    }
  }
  return out
}
