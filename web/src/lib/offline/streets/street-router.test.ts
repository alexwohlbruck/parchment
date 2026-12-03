import { describe, expect, it } from 'vitest'
import { decodeStreetGraph, nearestNode } from './street-graph'
import { pathManeuvers, shortestPath, travelTimes } from './street-router'
import { D, plus, streets } from '@/test/fixtures/offline/offline-fixtures'

describe('street routing', () => {
  const graph = decodeStreetGraph(plus)

  it('snaps to the nearest node and walks the streets between', () => {
    const from = nearestNode(graph, -0.0001, 0, 'walking')!
    const to = nearestNode(graph, D, D + 0.0001, 'walking')!
    const path = shortestPath(graph, from, to, 'walking')!
    expect(path.steps.map(s => s.edge)).toEqual([0, 2])
    expect(path.distance).toBeGreaterThan(150)
  })

  it('only takes a one-way street the wrong way when nothing else connects', () => {
    expect(travelTimes(graph, 0, 'cycling', 3600).has(3)).toBe(false)
    expect(travelTimes(graph, 3, 'cycling', 3600).has(0)).toBe(true)
    expect(shortestPath(graph, 0, 3, 'cycling')?.steps.map(s => s.edge)).toEqual([0, 2])
  })

  it('names a turn where the street changes', () => {
    const path = shortestPath(graph, 0, 3, 'walking')!
    const steps = pathManeuvers(graph, path, 'walking')
    expect(steps.map(s => [s.type, s.modifier, s.streetName])).toEqual([
      ['depart', undefined, 'Main St'],
      ['turn', 'left', 'Oak Ave'],
      ['destination', undefined, undefined],
    ])
  })
})
