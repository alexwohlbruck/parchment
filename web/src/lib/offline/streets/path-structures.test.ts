import { describe, expect, it } from 'vitest'
import type { EdgeStructure } from '@/types/offline-package.types'
import type { StructurePoint } from '@server/types/unified-routing.types'
import { BOTH, streets } from '@/test/fixtures/offline/offline-fixtures'
import { pathStructures } from './path-structures'
import { decodeStreetGraph } from './street-graph'

/** Edges of 100 m in a row, travelled there or back. */
function along(structures: EdgeStructure[] | undefined, edges = 6, back = false) {
  const nodes = Array.from({ length: edges + 1 }, (_, i): [number, number] => [0, i * 0.001])
  const graph = decodeStreetGraph({ ...streets(nodes, nodes.slice(1).map((_, i) => [i, i + 1, BOTH])), structures })
  graph.edgeLength.fill(100)
  const steps = nodes.slice(1).map((_, edge) => ({ edge, reverse: back }))
  return pathStructures(graph, { steps: back ? steps.reverse() : steps, distance: edges * 100, duration: 0 }, 0, edges * 100)
}
const bridge = (edge: number, lifts: [number, number], over: Partial<EdgeStructure> = {}): EdgeStructure => ({
  edge, startDistance: 0, endDistance: 100, kind: 'bridge', layer: 1, ways: [7], deck: 'd', source: 'surveyed',
  profile: lifts.map((lift, i): StructurePoint => [i * 100, 200 + lift, lift]), ...over,
})

describe('structures of an offline path', () => {
  it('tells an area saved without them from a path on the ground', () => {
    expect(along(undefined)).toBeUndefined()
    expect(along([])).toEqual([])
  })

  it('strings a bridge together edge by edge, the same from both ends', () => {
    const deck = [bridge(1, [0, 6]), bridge(2, [6, 8]), bridge(3, [8, 0], { ways: [8] })]
    expect(along(deck)).toEqual([{
      startDistance: 100, endDistance: 400, kind: 'bridge', layer: 1, ways: [7, 8], deck: 'd', source: 'surveyed',
      profile: [[100, 200, 0], [200, 206, 6], [300, 208, 8], [400, 200, 0]],
    }])
    expect(along(deck, 6, true)).toEqual([expect.objectContaining({
      startDistance: 200, endDistance: 500, ways: [8, 7], profile: [[200, 200, 0], [300, 208, 8], [400, 206, 6], [500, 200, 0]],
    })])
  })

  it('comes down past a bridge that ends in the air, as far as there is road', () => {
    expect(along([bridge(1, [0, 5])])![1]).toEqual({
      startDistance: 200, endDistance: 250, kind: 'ground', ways: [], source: 'estimated', profile: [[200, null, 5], [250, null, 0]],
    })
    const cut = along([bridge(4, [20, 20])])!
    expect(cut.map(s => s.kind)).toEqual(['ground', 'bridge', 'ground'])
    expect(cut[0].profile).toEqual([[200, null, 0], [400, null, 20]])
    expect(cut[2].profile).toEqual([[500, null, 20], [600, null, 10]])
  })

  it('goes straight between two bridges too close to come down between', () => {
    expect(along([bridge(1, [0, 8]), bridge(3, [8, 0], { deck: 'e' })])![1]).toMatchObject({ kind: 'ground', profile: [[200, 208, 8], [300, 208, 8]] })
  })

  it('eases the step where two decks meet at different heights', () => {
    const [a, b] = along([bridge(1, [0, 6]), bridge(2, [7, 0], { deck: 'e' })])!
    expect(a.profile!.at(-1)).toEqual([200, 206.5, 6.5])
    expect(b.profile![0]).toEqual([200, 206.5, 6.5])
    // Only next to the step.
    expect(a.profile![0]).toEqual([100, 200, 0])
    expect(a.profile![1]).toEqual([191.7, 205.5, 5.5])
  })

  it('keeps a bridge whose height is not known', () => {
    const unknown = bridge(2, [0, 0])
    delete unknown.profile
    expect(along([unknown])).toEqual([expect.objectContaining({ startDistance: 200, endDistance: 300, kind: 'bridge', ways: [7] })])
    expect(along([unknown])![0]).not.toHaveProperty('profile')
  })
})
