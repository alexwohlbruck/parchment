import { describe, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'
import { MapStrategy } from '@/services/map/strategies/map-strategy'

class FakeMarker {
  listeners = new Map<string, () => void>()
  position = { lng: 0, lat: 0 }
  map: unknown = null
  constructor(
    readonly element: HTMLElement,
    readonly draggable: boolean,
  ) {}
  setLngLat(position: { lng: number; lat: number }) {
    this.position = position
    return this
  }
  addTo(map: unknown) {
    this.map = map
    return this
  }
  getElement() {
    return this.element
  }
  getLngLat() {
    return this.position
  }
  on(name: string, listener: () => void) {
    this.listeners.set(name, listener)
  }
  remove() {}
}

class TestMapStrategy extends MapStrategy {
  made: FakeMarker[] = []
  constructor() {
    super(document.createElement('div'), {} as never)
    this.mapInstance = { name: 'map' }
  }
  protected createMarker(element: HTMLElement, draggable: boolean) {
    const marker = new FakeMarker(element, draggable)
    this.made.push(marker)
    return marker
  }
}

const Dot = defineComponent({ props: { label: String }, setup: (props) => () => h('i', props.label) })

describe('MapStrategy.addVueMarker', () => {
  it('mounts the component in a marker at the point, on the map, with its stacking order', () => {
    const strategy = new TestMapStrategy()
    strategy.addVueMarker('a', { lng: 1, lat: 2 }, Dot, { label: 'A' }, 3)

    const [marker] = strategy.made
    expect(marker.element.textContent).toBe('A')
    expect(marker.position).toEqual({ lng: 1, lat: 2 })
    expect(marker.map).toEqual({ name: 'map' })
    expect(marker.draggable).toBe(false)
    expect(marker.element.style.zIndex).toBe('3')
    expect(strategy.hasMarker('a')).toBe(true)
  })

  it('reports drags as plain coordinates when given drag handlers', () => {
    const strategy = new TestMapStrategy()
    const onDrag = vi.fn()
    const onDragEnd = vi.fn()
    strategy.addVueMarker('a', { lng: 1, lat: 2 }, Dot, {}, undefined, { onDrag, onDragEnd })

    const [marker] = strategy.made
    expect(marker.draggable).toBe(true)
    expect(marker.element.style.cursor).toBe('move')
    marker.position = { lng: 5, lat: 6 }
    marker.listeners.get('drag')!()
    marker.listeners.get('dragend')!()
    expect(onDrag).toHaveBeenCalledWith({ lng: 5, lat: 6 })
    expect(onDragEnd).toHaveBeenCalledWith({ lng: 5, lat: 6 })
  })

  it('replaces a marker added again under the same id', () => {
    const strategy = new TestMapStrategy()
    strategy.addVueMarker('a', { lng: 1, lat: 2 }, Dot)
    const removed = vi.spyOn(strategy.made[0], 'remove')
    strategy.addVueMarker('a', { lng: 3, lat: 4 }, Dot)

    expect(removed).toHaveBeenCalled()
    expect(strategy.made).toHaveLength(2)
  })
})
