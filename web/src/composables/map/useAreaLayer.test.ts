import { beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { mapEventBus } from '@/lib/event-bus'
import { ResselLayers } from '@/services/map/strategies/ressel-layers'

const service: { mapStrategy?: { mapInstance: unknown } } = {}
vi.mock('@/services/map/map.service', () => ({ useMapService: () => service }))

const { useAreaLayer } = await import('./useAreaLayer')

const ids = { source: 'area', fill: 'area-fill', line: 'area-line' }
const area = (west: number): GeoJSON.Feature => ({
  type: 'Feature',
  properties: {},
  geometry: { type: 'Polygon', coordinates: [[[west, 0], [west + 1, 0], [west + 1, 1], [west, 0]]] },
})

function styledMap() {
  const sources = new Map<string, any>()
  const layers = new Map<string, any>()
  return {
    sources,
    layers,
    getStyle: () => ({}),
    getSource: (id: string) => sources.get(id),
    addSource: (id: string, source: any) => sources.set(id, { ...source, setData(data: unknown) { this.data = data } }),
    removeSource: (id: string) => sources.delete(id),
    getLayer: (id: string) => layers.get(id),
    addLayer: (layer: any) => layers.set(layer.id, layer),
    removeLayer: (id: string) => layers.delete(id),
    setPaintProperty: vi.fn(),
  }
}

function resselMap() {
  const drawn = new Map<string, unknown>()
  const overlays = new ResselLayers(name => ({
    set: (data: unknown) => void drawn.set(name, data),
    remove: () => void drawn.delete(name),
    setLook: () => {},
    show: () => {},
  }) as any)
  return { drawn, getStyle: () => undefined, overlays: overlays as ResselLayers | null }
}

/** As the map service does it: the old map goes, the new one draws nothing until it says so. */
const switchTo = (map: unknown) => { service.mapStrategy = { mapInstance: map } }

describe('useAreaLayer across a change of engine', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('puts an open area on Ressel once it is up, and back on MapLibre', () => {
    const before = styledMap()
    switchTo(before)
    const data = ref(area(0))
    const active = ref(true)
    const scope = effectScope()
    scope.run(() => useAreaLayer(ids, () => active.value, () => data.value))
    expect([...before.layers.keys()]).toEqual(['area-fill', 'area-line'])

    const ressel = resselMap()
    const { overlays } = ressel
    ressel.overlays = null
    switchTo(ressel)
    data.value = area(5)
    expect(ressel.drawn.size).toBe(0)

    ressel.overlays = overlays
    mapEventBus.emit('overlays.ready', ressel as never)
    expect([...ressel.drawn.keys()]).toEqual(['area-fill', 'area-line'])
    expect(JSON.stringify(ressel.drawn.get('area-fill'))).toContain('[5,0]')

    const after = styledMap()
    switchTo(after)
    mapEventBus.emit('style.load', after as never)
    expect([...after.layers.keys()]).toEqual(['area-fill', 'area-line'])
    expect(JSON.stringify(after.sources.get('area').data)).toContain('[5,0]')

    active.value = false
    scope.stop()
  })

  it('draws nothing on the new engine when the area is closed', () => {
    const ressel = resselMap()
    switchTo(ressel)
    const scope = effectScope()
    scope.run(() => useAreaLayer(ids, () => false, () => area(0)))
    mapEventBus.emit('overlays.ready', ressel as never)
    expect(ressel.drawn.size).toBe(0)
    scope.stop()
  })
})
