import { afterEach, describe, expect, it, vi } from 'vitest'
import { ResselStyleLayers } from '@/services/map/strategies/ressel-style-layers'

const points = () => ({ type: 'geojson', data: { type: 'FeatureCollection', features: [] } })
const dots = (id: string, source = 'a') => ({ id, type: 'circle', source })

/** Keeps the layers as an engine would, bottom to top. */
function fakeEngine(refuses?: string) {
  let up: string[] = []
  const put = (layers: any[]) => {
    if (layers.some(({ id }) => id === refuses)) throw new Error('cannot read it')
    for (const { id, before } of layers) up.splice(before ? up.indexOf(before) : up.length, 0, id)
  }
  return {
    up: () => up,
    addStyleLayers: vi.fn(async (_name: string, { layers }: { sources?: object; layers: object[] }) => { put(layers); return [] as string[] }),
    changeStyleLayers: vi.fn(async (_name: string, { layers = {}, add = [] }: { layers?: object; add?: object[]; sources?: object }) => {
      up = up.filter(id => !(id in layers))
      put(add)
      return [] as string[]
    }),
    removeStyleLayers: vi.fn(() => { up = [] }),
    setStyleData: vi.fn(async () => {}),
  }
}

afterEach(() => { vi.restoreAllMocks() })

describe('ResselStyleLayers', () => {
  it('hands over what is asked for together as one change', async () => {
    const engine = fakeEngine()
    const layers = new ResselStyleLayers(engine)
    layers.addSource('a', points())
    layers.addLayer(dots('one'), true)
    layers.addLayer(dots('two'), true)
    await layers.settled()
    expect(engine.addStyleLayers).toHaveBeenCalledTimes(1)
    expect(engine.up()).toEqual(['one', 'two'])
  })

  it('keeps a hidden layer back and shows it in its place', async () => {
    const engine = fakeEngine()
    const layers = new ResselStyleLayers(engine)
    layers.addSource('a', points())
    layers.addLayer(dots('one'), true)
    layers.addLayer(dots('two'), false)
    layers.addLayer(dots('three'), true)
    await layers.settled()
    expect(engine.up()).toEqual(['one', 'three'])
    layers.show('two', true)
    await layers.settled()
    expect(engine.up()).toEqual(['one', 'two', 'three'])
    layers.show('one', false)
    await layers.settled()
    expect(engine.up()).toEqual(['two', 'three'])
  })

  it('moves a layer that is added again to the top', async () => {
    const engine = fakeEngine()
    const layers = new ResselStyleLayers(engine)
    layers.addSource('a', points())
    for (const id of ['one', 'two', 'three']) layers.addLayer(dots(id), true)
    await layers.settled()
    layers.addLayer(dots('one'), true)
    await layers.settled()
    expect(engine.up()).toEqual(['two', 'three', 'one'])
  })

  it('gives new data to a source that is up, and rebuilds the layers of one that was replaced', async () => {
    const engine = fakeEngine()
    const layers = new ResselStyleLayers(engine)
    layers.addSource('a', points())
    layers.addSource('b', points())
    layers.addLayer(dots('one'), true)
    layers.addLayer(dots('two', 'b'), true)
    await layers.settled()

    const data = { type: 'FeatureCollection', features: [] }
    layers.getSource('a')!.setData(data)
    await layers.settled()
    expect(engine.setStyleData).toHaveBeenCalledWith('parchment', 'a', data)

    layers.removeLayer('one')
    layers.removeSource('a')
    layers.addSource('a', points())
    layers.addLayer(dots('one'), true)
    await layers.settled()
    expect(engine.up()).toEqual(['two', 'one'])
    expect(Object.keys(engine.changeStyleLayers.mock.lastCall![1].sources!)).toEqual(['a'])
  })

  it('does not lose data that comes while its source goes up', async () => {
    const engine = fakeEngine()
    const layers = new ResselStyleLayers(engine)
    layers.addSource('a', points())
    layers.addLayer(dots('one'), true)
    const data = { type: 'FeatureCollection', features: [1] }
    engine.addStyleLayers.mockImplementationOnce(async () => { layers.getSource('a')!.setData(data); return [] })
    await layers.settled()
    await layers.settled()
    expect(engine.setStyleData).toHaveBeenCalledWith('parchment', 'a', data)
  })

  it('draws the others when one layer cannot be read', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const engine = fakeEngine('bad')
    const layers = new ResselStyleLayers(engine)
    layers.addSource('a', points())
    for (const id of ['one', 'bad', 'two']) layers.addLayer(dots(id), true)
    await layers.settled()
    expect(engine.up()).toEqual(['one', 'two'])
    expect(warn).toHaveBeenCalled()
  })

  it('clears everything once nothing is left, and starts again after', async () => {
    const engine = fakeEngine()
    const layers = new ResselStyleLayers(engine)
    layers.addSource('a', points())
    layers.addLayer(dots('one'), true)
    await layers.settled()
    layers.removeLayer('one')
    await layers.settled()
    expect(engine.removeStyleLayers).toHaveBeenCalled()
    layers.addLayer(dots('one'), true)
    await layers.settled()
    expect(engine.up()).toEqual(['one'])
    expect(engine.addStyleLayers).toHaveBeenCalledTimes(2)
  })
})
