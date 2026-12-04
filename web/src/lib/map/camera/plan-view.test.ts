import { describe, expect, it } from 'vitest'
import { globeRendersAt, isTopDown, ORTHO_FOV, planClipPlanes, roofEdgeOpacity, sphereVisibleAt } from './plan-view'

describe('globe zooms', () => {
  it('renders as a globe below zoom 12 and never on a flat projection', () => {
    expect(globeRendersAt(true, 11.9)).toBe(true)
    expect(globeRendersAt(true, 12)).toBe(false)
    expect(globeRendersAt(false, 3)).toBe(false)
  })

  it('shows a sphere only below zoom 6', () => {
    expect(sphereVisibleAt(true, 5.9)).toBe(true)
    expect(sphereVisibleAt(true, 6)).toBe(false)
    expect(sphereVisibleAt(false, 2)).toBe(false)
  })
})

describe('isTopDown', () => {
  it('tolerates the hair of pitch an eased animation settles on', () => {
    expect(isTopDown(0, false)).toBe(true)
    expect(isTopDown(-0.0005, false)).toBe(true)
    expect(isTopDown(0.01, false)).toBe(false)
  })

  it('is never top-down on the globe', () => {
    expect(isTopDown(0, true)).toBe(false)
  })
})

describe('planClipPlanes', () => {
  it('puts far four times near, scaled by the view height', () => {
    const planes = planClipPlanes(ORTHO_FOV, 800)
    expect(planes.farZ / planes.nearZ).toBeCloseTo(4)
    expect(planes.nearZ).toBeCloseTo(45836.6, 0)
    expect(planClipPlanes(ORTHO_FOV, 1600).nearZ).toBeCloseTo(planes.nearZ * 2)
  })
})

describe('roofEdgeOpacity', () => {
  it('fades from solid when flat to nothing at 8 degrees either way', () => {
    expect(roofEdgeOpacity(0)).toBe(1)
    expect(roofEdgeOpacity(4)).toBe(0.5)
    expect(roofEdgeOpacity(-2)).toBe(0.75)
    expect(roofEdgeOpacity(8)).toBe(0)
    expect(roofEdgeOpacity(45)).toBe(0)
  })

  it('quantises to two decimals', () => {
    expect(roofEdgeOpacity(1.234)).toBe(0.85)
  })
})
