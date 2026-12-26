import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { watchPointer } from '@/services/map/strategies/ressel-pointer'

function setUp() {
  const canvas = document.createElement('canvas')
  const under = { layers: new Set<string>() }
  const host = {
    hears: vi.fn(() => true),
    emit: vi.fn(),
    unproject: ({ x, y }: { x: number; y: number }) => ({ lng: x, lat: y }),
    hoverLayers: () => new Set(['dots', 'lines']),
    layersAt: vi.fn(() => under.layers),
    emitLayer: vi.fn(),
    holdStill: vi.fn(),
  }
  const stop = watchPointer(canvas, host)
  const fire = (type: string, options: PointerEventInit = {}) =>
    canvas.dispatchEvent(new PointerEvent(type, { pointerId: 1, pointerType: 'mouse', clientX: 3, clientY: 4, ...options }))
  const told = () => host.emitLayer.mock.calls.map(([type, layer]) => `${type} ${layer}`)
  return { host, under, stop, fire, told }
}

beforeEach(() => { vi.useFakeTimers() })
afterEach(() => { vi.useRealTimers() })

describe('watchPointer', () => {
  it('tells of the mouse as MapLibre does', () => {
    const { host, fire } = setUp()
    for (const type of ['pointerdown', 'pointermove', 'pointerup', 'pointerleave']) fire(type)
    expect(host.emit.mock.calls.map(([type]) => type)).toEqual(['mousedown', 'mousemove', 'mouseup', 'mouseout'])
    expect(host.emit.mock.calls[0][1]).toMatchObject({ point: { x: 3, y: 4 }, lngLat: { lng: 3, lat: 4 } })
  })

  it('counts the fingers', () => {
    const { host, fire } = setUp()
    fire('pointerdown', { pointerType: 'touch', pointerId: 1 })
    fire('pointerdown', { pointerType: 'touch', pointerId: 2 })
    expect(host.emit.mock.calls.map(([type, event]) => [type, event.points.length])).toEqual([['touchstart', 1], ['touchstart', 2]])
  })

  it('holds the map still from a press that is prevented until it ends', () => {
    const { host, fire } = setUp()
    host.emit.mockImplementationOnce((_type, event) => event.preventDefault())
    fire('pointerdown')
    expect(host.holdStill.mock.calls).toEqual([[true]])
    fire('pointerup', { pointerId: 2 })
    expect(host.holdStill).toHaveBeenCalledTimes(1)
    fire('pointerup')
    expect(host.holdStill).toHaveBeenLastCalledWith(false)
  })

  it('tells layers when the pointer comes, moves and goes', () => {
    const { host, under, fire, told } = setUp()
    under.layers = new Set(['dots', 'other'])
    fire('pointermove')
    fire('pointermove')
    vi.runAllTimers()
    expect(host.layersAt).toHaveBeenCalledTimes(1)
    expect(told()).toEqual(['mouseenter dots', 'mousemove dots'])

    host.emitLayer.mockClear()
    under.layers = new Set(['lines'])
    fire('pointermove')
    vi.runAllTimers()
    expect(told()).toEqual(['mouseleave dots', 'mouseenter lines', 'mousemove lines'])

    host.emitLayer.mockClear()
    fire('pointerleave')
    expect(told()).toEqual(['mouseleave lines'])
  })

  it('asks for nothing during a drag, nor after the map is gone', () => {
    const { host, stop, fire } = setUp()
    fire('pointermove', { buttons: 1 })
    fire('pointermove')
    stop()
    vi.runAllTimers()
    fire('pointermove')
    expect(host.layersAt).not.toHaveBeenCalled()
    expect(host.emit).toHaveBeenCalledTimes(2)
  })
})
