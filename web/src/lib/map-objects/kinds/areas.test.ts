import { describe, test, expect } from 'vitest'
import { areaObject } from './areas'

describe('planted areas', () => {
  test('a mapped shrub stands taller than scrub undergrowth may', () => {
    const heights = Array.from({ length: 50 }, (_, i) => areaObject('shrub', -80, 35, i, 7)!.height)
    expect(Math.min(...heights)).toBeGreaterThanOrEqual(1.5)
  })

  test('box-shaped shrubbery is clipped square, set in rows', () => {
    const boxes = Array.from({ length: 20 }, (_, i) => areaObject('shrubbery', -80, 35, i, 3, 'box')!)
    expect(new Set(boxes.map(b => b.model))).toEqual(new Set(['shrub-box']))
    expect(new Set(boxes.map(b => b.heading))).toEqual(new Set([0]))
    const loose = Array.from({ length: 20 }, (_, i) => areaObject('shrubbery', -80, 35, i, 3)!.model)
    expect(loose).not.toContain('shrub-box')
  })
})

/**
 * The layer projects objects itself rather than through `MercatorCoordinate`,
 * to avoid two allocations and a round trip through `latFromMercatorY` for
 * every tree on screen — see `project`. That is a copy of somebody else's
 * formula, so it is held to the original here: a drift would not throw, it
 * would move every tree a few metres and only show as objects sitting beside
 * the ground they belong to.
 */
