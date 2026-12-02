import { describe, expect, it } from 'vitest'
import { fadeTransitNetwork } from './transit-network-dim'

function fakeMap(layers: Record<string, unknown>) {
  const paint: Record<string, unknown> = { ...layers }
  return {
    paint,
    getStyle: () => ({ layers: Object.keys(layers).map(id => ({ id })) }),
    getLayer: (id: string) => (id in layers ? { id, type: 'line' } : undefined),
    getPaintProperty: (id: string) => paint[id],
    setPaintProperty: (id: string, _prop: string, value: unknown) => {
      paint[id] = value
    },
  }
}

describe('fadeTransitNetwork', () => {
  it('leaves a portolan layer it never faded as the renderer last set it', () => {
    const isolation = ['case', ['==', ['get', 'route'], '7'], 1, 0.3]
    const map = fakeMap({ 'portolan-ribbon-steady-_merged': isolation })
    fadeTransitNetwork(map, null)
    expect(map.paint['portolan-ribbon-steady-_merged']).toEqual(isolation)
  })

  it('puts back the opacity a layer had before it was faded', () => {
    const map = fakeMap({ 'portolan-ribbon-steady-_merged': 0.9 })
    fadeTransitNetwork(map, 0.2)
    expect(map.paint['portolan-ribbon-steady-_merged']).toBe(0.2)
    fadeTransitNetwork(map, null)
    expect(map.paint['portolan-ribbon-steady-_merged']).toBe(0.9)
  })
})
