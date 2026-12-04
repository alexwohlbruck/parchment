import { describe, expect, test } from 'vitest'
import type { RouteEdgeSegment } from '@/types/directions.types'
import { routeGradientStops } from '@/lib/directions/route-gradient'
import { getEdgeColor } from '@/lib/directions/route-profile-colors'

const edge = (startDistance: number, endDistance: number, surface: string) =>
  ({ startDistance, endDistance, surface }) as unknown as RouteEdgeSegment

const fractions = (expr: unknown[]) => expr.slice(3).filter((_, i) => i % 2 === 0) as number[]
const colors = (expr: unknown[]) => expr.slice(3).filter((_, i) => i % 2 === 1) as string[]

describe('routeGradientStops', () => {
  test('a route with no length or no edges is one flat colour', () => {
    const flat = ['interpolate', ['linear'], ['line-progress'], 0, '#abc', 1, '#abc']
    expect(routeGradientStops([edge(0, 10, 'paved')], 0, 'surface', '#abc', false)).toEqual(flat)
    expect(routeGradientStops([], 100, 'surface', '#abc', false)).toEqual(flat)
    expect(routeGradientStops([edge(5, 5, 'paved')], 100, 'surface', '#abc', false)).toEqual(flat)
  })

  test('blends across each colour change with strictly ascending stops', () => {
    const paved = edge(0, 500, 'asphalt')
    const gravel = edge(500, 1000, 'gravel')
    const a = getEdgeColor('surface', paved, '#abc')
    const b = getEdgeColor('surface', gravel, '#abc')
    expect(a).not.toBe(b)
    const expr = routeGradientStops([paved, gravel], 1000, 'surface', '#abc', false)
    expect(expr.slice(0, 3)).toEqual(['interpolate', ['linear'], ['line-progress']])
    expect(colors(expr)).toEqual([a, a, b, b])
    const f = fractions(expr)
    expect(f[0]).toBe(0)
    expect(f[1]).toBeCloseTo(0.496, 6)
    expect(f[2]).toBeCloseTo(0.504, 6)
    expect(f[3]).toBe(1)
    expect(f.every((x, i) => i === 0 || x > f[i - 1])).toBe(true)
  })

  test('a stretch no edge covers takes the fallback colour', () => {
    const expr = routeGradientStops([edge(400, 600, 'gravel')], 1000, 'surface', '#abc', false)
    const c = colors(expr)
    expect(c[0]).toBe('#abc')
    expect(c.at(-1)).toBe('#abc')
    expect(new Set(c).size).toBe(2)
  })
})
