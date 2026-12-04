import { describe, expect, test } from 'vitest'
import { routeFilterExpr, widthExpr } from './expressions'
import { ISOLATION_THIN, ISOLATION_WIDTH, isolationOffset, isolationOpacity, isolationWidth, OCCLUDED_OPACITY, type IsolationView } from './isolation'

const at = new Date('2026-03-02T15:00:00')
const network: IsolationView = { route: null, overridden: false, networkDimmed: false, dim: 0.25, at }
const isolated: IsolationView = { ...network, route: 'A' }
const overridden: IsolationView = { ...isolated, overridden: true }
const isA = routeFilterExpr('A', at)

describe('isolationOpacity', () => {
  test('leaves the network at its own opacity', () => {
    expect(isolationOpacity(0.9, false, network)).toBe(0.9)
  })

  test('fades a ghost copy to what shows through a building', () => {
    expect(isolationOpacity(0.9, true, network)).toEqual(['*', 0.9, OCCLUDED_OPACITY])
  })

  test('dims every ribbon when the network steps back with no route isolated', () => {
    expect(isolationOpacity(0.9, false, { ...network, networkDimmed: true })).toEqual(['*', 0.9, 0.25])
  })

  test('keeps the isolated route at full strength and dims the rest, per feature', () => {
    expect(isolationOpacity(0.9, false, isolated)).toEqual(['*', 0.9, ['case', isA, 1, 0.25]])
  })

  test('dims the route too once another line draws its real geometry', () => {
    expect(isolationOpacity(0.9, false, overridden)).toEqual(['*', 0.9, 0.25])
  })
})

describe('isolationWidth', () => {
  const boost = ['case', isA, ISOLATION_WIDTH, ISOLATION_THIN]

  test('leaves widths alone with nothing isolated', () => {
    expect(isolationWidth(widthExpr(2), network)).toEqual(widthExpr(2))
  })

  test('multiplies each zoom stop, keeping the interpolate top-level', () => {
    const out = isolationWidth(['interpolate', ['linear'], ['zoom'], 10, 1, 16, 4], isolated)
    expect(out).toEqual(['interpolate', ['linear'], ['zoom'], 10, ['*', 1, boost], 16, ['*', 4, boost]])
  })

  test('multiplies a constant width directly', () => {
    expect(isolationWidth(3, isolated)).toEqual(['*', 3, boost])
  })

  test('thins everything when the route is drawn by an override line', () => {
    expect(isolationWidth(3, overridden)).toEqual(['*', 3, ISOLATION_THIN])
  })

  test('leaves an expression it does not recognise untouched', () => {
    const odd = ['step', ['zoom'], 1, 12, 2]
    expect(isolationWidth(odd, isolated)).toBe(odd)
  })
})

describe('isolationOffset', () => {
  test('zeroes the isolated route at each zoom stop so it sits on its centreline', () => {
    const out = isolationOffset(['interpolate', ['linear'], ['zoom'], 11, 2, 14, 6], isolated)
    expect(out).toEqual(['interpolate', ['linear'], ['zoom'], 11, ['case', isA, 0, 2], 14, ['case', isA, 0, 6]])
  })

  test('zeroes a constant offset per feature', () => {
    expect(isolationOffset(4, isolated)).toEqual(['case', isA, 0, 4])
  })

  test('keeps slots with nothing isolated, under an override, or with no offset at all', () => {
    expect(isolationOffset(4, network)).toBe(4)
    expect(isolationOffset(4, overridden)).toBe(4)
    expect(isolationOffset(undefined, isolated)).toBeUndefined()
  })
})
