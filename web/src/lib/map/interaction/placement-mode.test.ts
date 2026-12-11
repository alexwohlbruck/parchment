import { describe, expect, it } from 'vitest'
import { eventPointerType, placementModeFor } from './placement-mode'

const desktop = { anyFine: true, primaryCoarse: false }
const phone = { anyFine: false, primaryCoarse: true }
const touchLaptop = { anyFine: true, primaryCoarse: true }

describe('placementModeFor', () => {
  it('uses the crosshair for a touch or pen long-press, whatever is attached', () => {
    expect(placementModeFor('touch', desktop)).toBe('crosshair')
    expect(placementModeFor('pen', desktop)).toBe('crosshair')
  })

  it('places by click for a right-click, even on a touchscreen', () => {
    expect(placementModeFor('mouse', phone)).toBe('tap')
  })

  it('falls back to the crosshair when no fine pointer is attached', () => {
    expect(placementModeFor(null, phone)).toBe('crosshair')
    expect(placementModeFor('', { anyFine: false, primaryCoarse: false })).toBe('crosshair')
  })

  it('falls back to the primary pointer when a fine one is attached', () => {
    expect(placementModeFor(undefined, desktop)).toBe('tap')
    expect(placementModeFor(undefined, touchLaptop)).toBe('crosshair')
  })
})

describe('eventPointerType', () => {
  it('reads a pointer event', () => {
    expect(eventPointerType({ type: 'contextmenu', pointerType: 'touch' } as unknown as Event)).toBe('touch')
  })

  it('treats a touch event as touch', () => {
    expect(eventPointerType({ type: 'touchstart' } as Event)).toBe('touch')
  })

  it('is unknown for a plain mouse event or none', () => {
    expect(eventPointerType({ type: 'contextmenu' } as Event)).toBeNull()
    expect(eventPointerType(undefined)).toBeNull()
  })
})
