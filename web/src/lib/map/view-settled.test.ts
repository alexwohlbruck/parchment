import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Map as MaplibreMap } from 'maplibre-gl'
import { FOLLOW_FRAME, FOLLOW_SETTLE_MS, onViewSettled } from './view-settled'

function fakeMap() {
  const listeners = new Set<(event: object) => void>()
  return {
    on: (_: string, fn: (event: object) => void) => listeners.add(fn),
    off: (_: string, fn: (event: object) => void) => listeners.delete(fn),
    moveEnd: (data: object = {}) => listeners.forEach(fn => fn({ type: 'moveend', ...data })),
    listeners,
  }
}

describe('onViewSettled', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  it('passes a user move straight through', () => {
    const map = fakeMap()
    const settled = vi.fn()
    onViewSettled(map as unknown as MaplibreMap, settled)
    map.moveEnd()
    map.moveEnd()
    expect(settled).toHaveBeenCalledTimes(2)
  })

  it('lands a following camera at most once per interval, ending on its last frame', () => {
    const map = fakeMap()
    const settled = vi.fn()
    onViewSettled(map as unknown as MaplibreMap, settled)
    for (let i = 0; i < 60; i++) {
      map.moveEnd(FOLLOW_FRAME)
      vi.advanceTimersByTime(16)
    }
    expect(settled).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(FOLLOW_SETTLE_MS)
    expect(settled).toHaveBeenCalledTimes(2)
  })

  it('stops listening once the last listener leaves', () => {
    const map = fakeMap()
    const offA = onViewSettled(map as unknown as MaplibreMap, () => {})
    const offB = onViewSettled(map as unknown as MaplibreMap, () => {})
    expect(map.listeners.size).toBe(1)
    offA()
    offB()
    expect(map.listeners.size).toBe(0)
  })
})
