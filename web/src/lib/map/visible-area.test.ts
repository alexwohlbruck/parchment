import { describe, expect, it } from 'vitest'
import { calculateVisibleArea } from './visible-area'

const viewport = { width: 1000, height: 800 }

describe('calculateVisibleArea', () => {
  it('returns the viewport when there are no obstacles', () => {
    expect(calculateVisibleArea([], viewport)).toEqual({ x: 0, y: 0, width: 1000, height: 800 })
  })

  it('takes the larger remaining side for each obstacle in turn', () => {
    const area = calculateVisibleArea(
      [
        { x: 0, y: 0, width: 300, height: 800 },
        { x: 300, y: 600, width: 700, height: 200 },
      ],
      viewport,
    )
    expect(area).toEqual({ x: 300, y: 0, width: 700, height: 600 })
  })

  it('keeps the area when an obstacle leaves nothing on any side', () => {
    const area = calculateVisibleArea([{ x: 0, y: 0, width: 1000, height: 800 }], viewport)
    expect(area).toEqual({ x: 0, y: 0, width: 1000, height: 800 })
  })
})
