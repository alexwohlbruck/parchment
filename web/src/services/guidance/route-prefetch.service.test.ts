import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Map as MaplibreMap } from 'maplibre-gl'
import type { MeasuredLine } from '@/lib/guidance/nav-route'
import { createRoutePrefetch } from './route-prefetch.service'

/** North along a meridian, a point every kilometre. */
const route: MeasuredLine = {
  points: Array.from({ length: 21 }, (_, i) => ({ lng: -80.84, lat: 35 + i / 111.32 })),
  cumulative: Float64Array.from({ length: 21 }, (_, i) => i * 1000),
  length: 20000,
}

describe('tiles ahead on a route', () => {
  let asked: string[]
  let zoom: number
  const zooms = () => [...new Set(asked.map(url => url.split('/')[1]))]
  const setUp = () =>
    createRoutePrefetch({
      getZoom: () => zoom,
      getLayersOrder: () => ['roads'],
      getLayer: () => ({ source: 'base' }),
      getSource: () => ({ type: 'vector', tiles: ['t/{z}/{x}/{y}'], minzoom: 0, maxzoom: 14 }),
    } as unknown as MaplibreMap)

  beforeEach(() => {
    asked = []
    vi.stubGlobal('fetch', vi.fn((url: string) => (asked.push(url), Promise.resolve(new Response()))))
  })
  afterEach(() => vi.unstubAllGlobals())

  it('waits until the camera has flown in from the route preview', async () => {
    const prefetch = setUp()
    for (const flying of [12.77, 14.9, 16.8]) {
      zoom = flying
      prefetch.update(route, 0, 'driving')
    }
    expect(asked).toEqual([])
    zoom = 16.82
    prefetch.update(route, 5, 'driving')
    await vi.waitFor(() => expect(asked.length).toBeGreaterThan(6))
    expect(zooms()).toEqual(['14'])
  })

  it('fetches each tile once, and more halfway', async () => {
    zoom = 16.7
    const prefetch = setUp()
    prefetch.update(route, 0, 'driving')
    prefetch.update(route, 10, 'driving')
    await vi.waitFor(() => expect(asked.length).toBeGreaterThan(6))
    prefetch.update(route, 3000, 'driving')
    const before = asked.length
    prefetch.update(route, 5000, 'driving')
    prefetch.update(route, 5010, 'driving')
    await vi.waitFor(() => expect(asked.length).toBeGreaterThan(before))
    expect(new Set(asked).size).toBe(asked.length)
  })
})
