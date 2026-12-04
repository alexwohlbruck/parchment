import { describe, it, test, expect } from 'vitest'
import {
  calculateCameraPadding,
  beyondMapPadding,
  calculateFitPadding,
  areaKey,
  paddingEquals,
  paddingShift,
  paddingStep,
  withExtraPadding,
  roundPadding,
  toContainerRect,
} from './map-padding'

/**
 * The desktop sidebar is a flex sibling of the map canvas, so the canvas
 * origin is already inset by its width — and that width is now whatever the
 * user dragged the rail to.
 */
describe('toContainerRect', () => {
  it('is a no-op when the container fills the viewport', () => {
    const visible = { x: 0, y: 240, width: 390, height: 600 }
    expect(toContainerRect(visible, { left: 0, top: 0 })).toEqual(visible)
  })

  it('drops the container offset out of the visible rect', () => {
    // 1280px viewport, 320px sidebar, a 400px drawer over the canvas.
    const visible = { x: 720, y: 0, width: 560, height: 800 }
    expect(toContainerRect(visible, { left: 320, top: 0 })).toEqual({
      x: 400,
      y: 0,
      width: 560,
      height: 800,
    })
  })
})

describe('calculateFitPadding', () => {
  it('measures the gutters from the container, not the viewport', () => {
    const viewportSpace = { x: 720, y: 0, width: 560, height: 800 }
    const containerSpace = toContainerRect(viewportSpace, { left: 320, top: 0 })

    // 960 x 800 canvas: 5% of 960 = 48 side margin, 8% of 800 = 64 top/bottom.
    const padding = calculateFitPadding(containerSpace, 960, 800)
    expect(padding.left).toBe(400 + 48)
    expect(padding.right).toBe(48)
    expect(padding.top).toBe(64)
    expect(padding.bottom).toBe(64)

    // Uncorrected, the drawer gutter would carry the sidebar's width too.
    expect(calculateFitPadding(viewportSpace, 960, 800).left).toBe(720 + 48)
  })

  it('never returns a negative gutter', () => {
    const padding = calculateFitPadding(
      { x: -20, y: -10, width: 1000, height: 900 },
      960,
      800,
    )
    expect(padding.left).toBe(48)
    expect(padding.top).toBe(64)
  })
})

describe('calculateCameraPadding', () => {
  test('returns null when the container has no size yet', () => {
    expect(calculateCameraPadding({ x: 0, y: 0, width: 0, height: 0 }, 0, 0)).toBeNull()
  })

  test('reports no padding when nothing occludes the map', () => {
    const result = calculateCameraPadding(
      { x: 0, y: 0, width: 800, height: 600 }, 800, 600,
    )
    expect(result).toEqual({
      padding: { top: 0, bottom: 0, left: 0, right: 0 },
      isFullyVisible: true,
    })
  })

  test('pads by the occluded gutter on each side', () => {
    const result = calculateCameraPadding(
      { x: 100, y: 50, width: 600, height: 400 }, 800, 600,
    )
    expect(result).toEqual({
      padding: { left: 100, top: 50, right: 100, bottom: 150 },
      isFullyVisible: false,
    })
  })

  test('caps each side at half its dimension so the centre stops at the midpoint', () => {
    // A sheet covering the bottom 90% would otherwise push the centre off-screen.
    const result = calculateCameraPadding(
      { x: 0, y: 0, width: 800, height: 60 }, 800, 600,
    )
    expect(result!.padding.bottom).toBe(300)
  })

  test('never returns negative padding for a rect larger than the container', () => {
    const result = calculateCameraPadding(
      { x: -50, y: -50, width: 900, height: 700 }, 800, 600,
    )
    expect(Object.values(result!.padding).every(v => v >= 0)).toBe(true)
  })
})

describe('roundPadding', () => {
  it('rounds every side to whole pixels', () => {
    expect(
      roundPadding({ top: 0.4, right: 12.5, bottom: 421.9, left: 0 }),
    ).toEqual({ top: 0, right: 13, bottom: 422, left: 0 })
  })
})

describe('paddingEquals', () => {
  const applied = { top: 0, right: 0, bottom: 422, left: 0 }

  it('treats sub-pixel drift as equal', () => {
    expect(
      paddingEquals(applied, { top: 0.2, right: 0, bottom: 421.8, left: 0 }),
    ).toBe(true)
  })

  it('sees a one-pixel move', () => {
    expect(
      paddingEquals(applied, { top: 0, right: 0, bottom: 421, left: 0 }),
    ).toBe(false)
  })
})

describe('beyondMapPadding', () => {
  test('leaves the part of the fit the map padding does not already cover', () => {
    expect(beyondMapPadding({ top: 200, right: 20, bottom: 560, left: 20 }, { top: 116, right: 0, bottom: 195, left: 0 }))
      .toEqual({ top: 84, right: 20, bottom: 365, left: 20 })
    expect(beyondMapPadding({ top: 50, right: 0, bottom: 0, left: 0 }, { top: 116, right: 0, bottom: 0, left: 0 }).top).toBe(0)
  })
})

describe('withExtraPadding', () => {
  const base = { top: 10, right: 20, bottom: 30, left: 40 }

  it('adds one margin to every side', () => {
    expect(withExtraPadding(base, 5)).toEqual({ top: 15, right: 25, bottom: 35, left: 45 })
  })

  it('adds per-side margins, treating missing sides as none', () => {
    expect(withExtraPadding(base, { top: 100, left: 1 })).toEqual({ top: 110, right: 20, bottom: 30, left: 41 })
  })

  it('leaves the padding alone with nothing extra', () => {
    expect(withExtraPadding(base, undefined)).toEqual(base)
  })
})

describe('paddingShift', () => {
  it('moves the focal point by half the change in each axis', () => {
    const next = { top: 0, right: 0, bottom: 200, left: 400 }
    expect(paddingShift({}, next)).toEqual({ dx: 200, dy: -100 })
  })

  it('is nothing when both sides of an axis grow together', () => {
    const old = { top: 10, right: 10, bottom: 10, left: 10 }
    expect(paddingShift(old, { top: 50, right: 50, bottom: 50, left: 50 })).toEqual({ dx: 0, dy: 0 })
  })
})

describe('areaKey', () => {
  it('is the same for areas that differ by less than a pixel', () => {
    expect(areaKey({ x: 0.2, y: 10.4, width: 300.4, height: 200 })).toBe(areaKey({ x: 0, y: 10, width: 300, height: 200.3 }))
    expect(areaKey({ x: 0, y: 10, width: 301, height: 200 })).not.toBe(areaKey({ x: 0, y: 10, width: 300, height: 200 }))
  })
})

describe('paddingStep', () => {
  const none = { top: 0, right: 0, bottom: 0, left: 0 }
  const target = { ...none, left: 400 }
  const state = { target, current: none, pointersHeld: false, moving: false, fitOwesPadding: false }

  it('does nothing when the map already has the padding', () => {
    expect(paddingStep({ ...state, current: target, moving: true, pointersHeld: true })).toBe('unchanged')
  })

  it('waits while a finger is down, before anything else', () => {
    expect(paddingStep({ ...state, pointersHeld: true, moving: true })).toBe('wait-for-release')
  })

  it('waits for a moving camera to land', () => {
    expect(paddingStep({ ...state, moving: true, fitOwesPadding: true })).toBe('after-move')
  })

  it('sets padding without moving the scene after a fit, and normally otherwise', () => {
    expect(paddingStep({ ...state, fitOwesPadding: true })).toBe('set-in-place')
    expect(paddingStep(state)).toBe('set')
  })
})
