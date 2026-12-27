import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Map as MaplibreMap } from 'maplibre-gl'
import type { MeasuredLine } from '@/lib/guidance/nav-route'
import type { ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'
import { createResselRoutePrefetch, createRoutePrefetch } from './route-prefetch.service'

/** North along a meridian, a point every kilometre. */
const route: MeasuredLine = {
  points: Array.from({ length: 21 }, (_, i) => ({ lng: -80.84, lat: 35 + i / 111.32 })),
  cumulative: Float64Array.from({ length: 21 }, (_, i) => i * 1000),
  length: 20000,
}

afterEach(() => vi.unstubAllGlobals())

describe('tiles ahead on Ressel', () => {
  const setUp = () => {
    const fetchTiles = vi.fn((..._: any[]) => Promise.resolve())
    // As many tiles as a wide strip needs: 1000 m is too many.
    const tilesFor = vi.fn(({ area }: any) => ({ total: area.metres / 4 }))
    const getZoom = vi.fn(() => 16.7)
    const map = { engine: { fetchTiles, tilesFor }, getZoom } as unknown as ResselMapFacade
    const prefetch = createResselRoutePrefetch(map)
    // The first position only tells where the camera is.
    prefetch.update(route, 0, 'driving')
    return { fetchTiles, tilesFor, getZoom, map, prefetch }
  }
  const northOf = (call: any[]) => call[0].area.along.map((p: { lat: number }) => Math.round((p.lat - 35) * 111.32 * 10) / 10)

  it('asks for the road ahead at the zooms it draws from, and for more halfway', () => {
    const { fetchTiles, prefetch } = setUp()
    prefetch.update(route, 500, 'driving')
    prefetch.update(route, 2400, 'driving')
    expect(fetchTiles).toHaveBeenCalledTimes(1)
    expect(fetchTiles.mock.calls[0][0]).toMatchObject({ zooms: [16, 17], limit: 200, area: { metres: 750 } })
    expect(northOf(fetchTiles.mock.calls[0])).toEqual([0.5, 1, 2, 3, 4, 4.5])
    prefetch.update(route, 2600, 'driving')
    expect(northOf(fetchTiles.mock.calls[1])).toEqual([4.5, 5, 6, 6.6])
  })

  it('waits until the camera has flown in', () => {
    const { fetchTiles, getZoom, prefetch } = setUp()
    for (const zoom of [9.2, 13.8, 15.1]) {
      getZoom.mockReturnValue(zoom)
      prefetch.update(route, 0, 'driving')
    }
    expect(fetchTiles).not.toHaveBeenCalled()
    getZoom.mockReturnValue(15.12)
    prefetch.update(route, 0, 'driving')
    expect(fetchTiles.mock.calls[0][0]).toMatchObject({ zooms: [15, 16] })
  })

  it('asks for the narrowest strip where every one is too many', () => {
    const { fetchTiles, tilesFor, prefetch } = setUp()
    tilesFor.mockReturnValue({ total: 900 })
    prefetch.update(route, 0, 'driving')
    expect(fetchTiles.mock.calls[0][0]).toMatchObject({ limit: 200, area: { metres: 250 } })
  })

  it('stops at the end of the route', () => {
    const { fetchTiles, prefetch } = setUp()
    prefetch.update(route, 17000, 'driving')
    expect(northOf(fetchTiles.mock.calls[0])).toEqual([17, 18, 19, 20])
    prefetch.update(route, 19500, 'driving')
    expect(fetchTiles).toHaveBeenCalledTimes(1)
  })

  it('waits for the engine, and does without on one that cannot', () => {
    const { fetchTiles, map, prefetch } = setUp()
    const engine = map.engine
    map.engine = null
    prefetch.update(route, 0, 'driving')
    map.engine = engine
    prefetch.update(route, 0, 'driving')
    expect(fetchTiles).toHaveBeenCalledTimes(1)
    map.engine = {} as ResselMapFacade['engine']
    expect(() => prefetch.update(route, 5000, 'driving')).not.toThrow()
  })

  it('ends what still runs when guidance stops', () => {
    const { fetchTiles, prefetch } = setUp()
    prefetch.update(route, 0, 'walking')
    const { signal } = fetchTiles.mock.calls[0][1]
    prefetch.stop()
    expect(signal.aborted).toBe(true)
  })
})

it('fetches each tile ahead once on MapLibre', async () => {
  const asked: string[] = []
  vi.stubGlobal('fetch', vi.fn((url: string) => (asked.push(url), Promise.resolve(new Response()))))
  const map = {
    getZoom: () => 14.5,
    getLayersOrder: () => ['roads', 'names'],
    getLayer: () => ({ source: 'base' }),
    getSource: () => ({ type: 'vector', tiles: ['t/{z}/{x}/{y}'], minzoom: 0, maxzoom: 14 }),
  } as unknown as MaplibreMap
  const prefetch = createRoutePrefetch(map)
  prefetch.update(route, 0, 'driving')
  await vi.waitFor(() => expect(asked.length).toBeGreaterThan(6))
  prefetch.update(route, 3000, 'driving')
  const before = asked.length
  prefetch.update(route, 5000, 'driving')
  await vi.waitFor(() => expect(asked.length).toBeGreaterThan(before))
  expect(new Set(asked).size).toBe(asked.length)
  expect(asked.every(url => url.startsWith('t/14/'))).toBe(true)
})
