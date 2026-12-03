import { describe, expect, it, vi } from 'vitest'
import { onRotationGestureSettled } from './rotation-gesture'

function fakeMap() {
  const listeners: Record<string, ((event: any) => void)[]> = {}
  return {
    on(type: string, listener: (event: any) => void) {
      ;(listeners[type] ??= []).push(listener)
    },
    fire(type: string, event: any = {}) {
      listeners[type]?.forEach(listener => listener(event))
    },
  }
}

describe('onRotationGestureSettled', () => {
  it('waits for release momentum to finish before settling', () => {
    const map = fakeMap()
    const settled = vi.fn()
    onRotationGestureSettled(map, settled)

    map.fire('rotateend', { originalEvent: {} })
    expect(settled).not.toHaveBeenCalled()
    map.fire('moveend', { originalEvent: {} })
    expect(settled).toHaveBeenCalledTimes(1)
  })

  it('settles once when the momentum also turns the map', () => {
    const map = fakeMap()
    const settled = vi.fn()
    onRotationGestureSettled(map, settled)

    map.fire('rotateend', { originalEvent: {} })
    map.fire('rotateend', { originalEvent: {} })
    map.fire('moveend', { originalEvent: {} })
    map.fire('moveend')
    expect(settled).toHaveBeenCalledTimes(1)
  })

  it('ignores programmatic rotations', () => {
    const map = fakeMap()
    const settled = vi.fn()
    onRotationGestureSettled(map, settled)

    map.fire('rotateend')
    map.fire('moveend')
    expect(settled).not.toHaveBeenCalled()
  })
})
