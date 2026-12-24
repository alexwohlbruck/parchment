import { beforeEach, describe, expect, it, vi } from 'vitest'

const service: { mapStrategy?: { mapInstance: unknown } } = {}
vi.mock('@/services/map/map.service', () => ({ useMapService: () => service }))

const { useMapOverlay } = await import('./map-overlay.service')

function fakeMap() {
  const sources = new Map<string, { data: unknown; lineMetrics?: boolean; setData: (data: unknown) => void }>()
  const layers: string[] = []
  return {
    sources,
    layers,
    setPaintProperty: vi.fn(),
    setLayoutProperty: vi.fn(),
    moveLayer: vi.fn(),
    getStyle: () => ({}),
    getSource: (id: string) => sources.get(id),
    addSource(id: string, { data, lineMetrics }: { data: unknown; lineMetrics?: boolean }) {
      const source = { data, lineMetrics, setData(next: unknown) { source.data = next } }
      sources.set(id, source)
    },
    removeSource(id: string) {
      if (layers.length) throw new Error('source in use')
      sources.delete(id)
    },
    getLayer: (id: string) => (layers.includes(id) ? { id } : undefined),
    addLayer: ({ id }: { id: string }) => { layers.push(id) },
    removeLayer: (id: string) => { layers.splice(layers.indexOf(id), 1) },
  }
}

const overlay = () => useMapOverlay(() => ({
  sources: { area: 'first', edge: 'edge' },
  layers: [{ id: 'fill', type: 'fill', source: 'area' }, { id: 'line', type: 'line', source: 'edge' }],
}))

describe('useMapOverlay', () => {
  let map: ReturnType<typeof fakeMap>
  beforeEach(() => {
    map = fakeMap()
    service.mapStrategy = { mapInstance: map }
  })

  it('adds its layers once, updates them, and takes everything down', () => {
    const drawn = overlay()
    drawn.add()
    drawn.add()
    expect(map.layers).toEqual(['fill', 'line'])

    drawn.setData('area', 'second')
    expect(map.sources.get('area')!.data).toBe('second')

    drawn.paint('fill-color', { fill: 'red', missing: 'blue' })
    expect(map.setPaintProperty.mock.calls).toEqual([['fill', 'fill-color', 'red']])

    drawn.remove()
    expect(map.layers).toEqual([])
    expect(map.sources.size).toBe(0)
  })

  it('puts back a layer that went missing, without replacing the others', () => {
    const drawn = overlay()
    drawn.add()
    drawn.setData('area', 'second')
    map.removeLayer('fill')
    drawn.add()
    expect(map.layers).toEqual(['line', 'fill'])
    expect(map.sources.get('area')!.data).toBe('second')
  })

  it('measures only the lines that carry a gradient', () => {
    useMapOverlay(() => ({ sources: { plain: 1, graded: 2 }, gradientSources: ['graded'], layers: [] })).add()
    expect(map.sources.get('plain')!.lineMetrics).toBeUndefined()
    expect(map.sources.get('graded')!.lineMetrics).toBe(true)
  })

  it('stacks and hides only layers that are up', () => {
    const drawn = overlay()
    drawn.add()
    drawn.moveBelow('fill', 'line')
    drawn.moveBelow('fill', 'gone')
    drawn.moveBelow('gone')
    expect(map.moveLayer.mock.calls).toEqual([['fill', 'line'], ['fill', undefined]])

    drawn.show('line', false)
    drawn.show('gone', true)
    expect(map.setLayoutProperty.mock.calls).toEqual([['line', 'visibility', 'none']])
  })

  it('does nothing without a map or on an engine without a style', () => {
    for (const strategy of [undefined, { mapInstance: {} }]) {
      service.mapStrategy = strategy
      const drawn = overlay()
      expect(() => { drawn.add(); drawn.setData('area', 1); drawn.paint('p', { fill: 1 }); drawn.show('fill', true); drawn.moveBelow('fill'); drawn.remove() }).not.toThrow()
    }
  })
})
