/**
 * Switching the Transit group off takes the network off the map, and
 * switching it back on puts it there again — both while isStyleLoaded() is
 * false, which it is whenever any pyramid has a tile in flight.
 */

import { describe, test, expect, vi, beforeEach, afterEach } from 'vitest'

vi.mock('maplibre-gl', () => ({ getVersion: () => '6.4.1-transit.3' }))
vi.mock('@/router', () => ({ default: {}, AppRoute: {} }))
vi.mock('@/lib/api', () => ({ api: { defaults: { baseURL: 'http://test' } } }))

import { usePortolanTransitService } from '@/services/layers/features/portolan/portolan-transit.service'
import { MapEngine, MapTheme } from '@/types/map.types'

const FLAG_KEY = 'parchment.portolan-transit'

/** A map whose style already carries a built portolan network. */
function fakeMap(opts: { styleLoaded?: boolean } = {}) {
  const layers = [
    { id: 'background' },
    { id: 'road-label' },
    { id: 'portolan-ribbon-1-steady-nyc' },
    { id: 'portolan-station-markers' },
  ]
  const sources: Record<string, unknown> = {
    basemap: {},
    'portolan-tiles-nyc': {},
    'portolan-stations': {},
  }
  return {
    style: {},
    isStyleLoaded: () => opts.styleLoaded ?? false,
    // Both engines serialize on getStyle(); copies, or removal walks the
    // array it is splicing.
    getStyle: () => ({ layers: [...layers], sources: { ...sources } }),
    getLayer: (id: string) => layers.find(l => l.id === id),
    getSource: (id: string) => sources[id],
    removeLayer: (id: string) => {
      const i = layers.findIndex(l => l.id === id)
      if (i >= 0) layers.splice(i, 1)
    },
    removeSource: (id: string) => {
      delete sources[id]
    },
    on: () => {},
    off: () => {},
    once: vi.fn(),
    layers,
    sources,
  }
}

function strategyFor(map: unknown) {
  return {
    mapInstance: map,
    options: { engine: MapEngine.MAPLIBRE, theme: MapTheme.LIGHT },
  } as any
}

const portolanIds = (map: ReturnType<typeof fakeMap>) => ({
  layers: map.layers.filter(l => l.id.startsWith('portolan-')).map(l => l.id),
  sources: Object.keys(map.sources).filter(s => s.startsWith('portolan-')),
})

describe('portolan teardown', () => {
  beforeEach(() => {
    // The enablement path that needs no pinia.
    localStorage.setItem(FLAG_KEY, '1')
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.resolve({ ok: false, json: () => Promise.resolve([]) })),
    )
  })

  afterEach(() => {
    localStorage.removeItem(FLAG_KEY)
    vi.unstubAllGlobals()
  })

  test('removes every portolan layer and source while tiles are still in flight', () => {
    const service = usePortolanTransitService()
    const map = fakeMap({ styleLoaded: false })

    service.initializePortolanTransit(strategyFor(map))
    expect(portolanIds(map).layers.length).toBeGreaterThan(0)

    service.teardownPortolanTransit()

    expect(portolanIds(map)).toEqual({ layers: [], sources: [] })
  })

  test('leaves the basemap alone', () => {
    const service = usePortolanTransitService()
    const map = fakeMap({ styleLoaded: true })

    service.initializePortolanTransit(strategyFor(map))
    service.teardownPortolanTransit()

    expect(map.layers.map(l => l.id)).toEqual(['background', 'road-label'])
    expect(Object.keys(map.sources)).toEqual(['basemap'])
  })

  test('is safe on a map with no style at all', () => {
    const service = usePortolanTransitService()
    const map = { ...fakeMap(), style: null }

    service.initializePortolanTransit(strategyFor(map))
    expect(() => service.teardownPortolanTransit()).not.toThrow()
  })
})

describe('portolan rebuild', () => {
  const sleep = (ms: number) => new Promise(r => setTimeout(r, ms))

  afterEach(() => {
    localStorage.removeItem(FLAG_KEY)
    vi.unstubAllGlobals()
  })

  test('retries a style that could not take layers instead of waiting for an idle', async () => {
    // The feed index is probed once per module instance — take a fresh one.
    vi.resetModules()
    localStorage.setItem(FLAG_KEY, '1')
    vi.stubGlobal(
      'fetch',
      vi.fn(() =>
        Promise.resolve({
          ok: true,
          json: () =>
            Promise.resolve([{ feed: 'nyc', bounds: [-74.3, 40.5, -73.6, 41], maxzoom: 16 }]),
        }),
      ),
    )
    const { usePortolanTransitService: freshService } = await import(
      './portolan-transit.service'
    )

    // Still being parsed: no layers, so nothing to insert beneath.
    const unparsed = { ...fakeMap(), getStyle: vi.fn(() => ({ layers: [], sources: {} })) }
    const service = freshService()
    service.initializePortolanTransit(strategyFor(unparsed))
    await sleep(50)

    expect(unparsed.once).not.toHaveBeenCalled()
    const firstLook = unparsed.getStyle.mock.calls.length
    await sleep(400)
    expect(unparsed.getStyle.mock.calls.length).toBeGreaterThan(firstLook)

    service.teardownPortolanTransit()
  })
})

describe('portolan merged tiers', () => {
  const sleep = (ms: number) => new Promise(r => setTimeout(r, ms))
  const NYC = { feed: 'nyc', bounds: [-74.3, 40.5, -73.6, 41], maxzoom: 16 }
  const AMTRAK = { feed: 'amtrak', bounds: [-80, 35, -70, 45], maxzoom: 15 }
  const ODD = { feed: 'odd', bounds: [-74.1, 40.6, -73.8, 40.9], maxzoom: 16 }

  /** A map that takes sources and layers; anything else it is asked is a no-op. */
  function mountingMap() {
    const layers: any[] = [{ id: 'background' }, { id: 'road-label', type: 'symbol' }]
    const sources: Record<string, any> = { basemap: {} }
    const addLayer = (spec: any, before?: string) => {
      const i = before ? layers.findIndex(l => l.id === before) : -1
      layers.splice(i >= 0 ? i : layers.length, 0, spec)
    }
    const addSource = (id: string, spec: any) => {
      sources[id] = { ...spec, setData: () => {} }
    }
    const target: Record<string, any> = {
      style: { addLayer, addSource },
      addLayer,
      addSource,
      getLayersOrder: () => layers.map(l => l.id),
      getLayer: (id: string) => layers.find(l => l.id === id),
      getSource: (id: string) => sources[id],
      removeLayer: (id: string) => {
        const i = layers.findIndex(l => l.id === id)
        if (i >= 0) layers.splice(i, 1)
      },
      removeSource: (id: string) => {
        delete sources[id]
      },
      getStyle: () => ({ layers: [...layers], sources: { ...sources } }),
      getBounds: () => ({ getWest: () => -74, getSouth: () => 40.7, getEast: () => -73.9, getNorth: () => 40.8 }),
      querySourceFeatures: () => [],
      sources,
    }
    return new Proxy(target, { get: (t, k: string) => (k in t ? t[k] : () => undefined) }) as any
  }

  const LOCAL = { feeds: ['nyc'], maxzoom: 18, version: 'v1' }
  const INTERCITY = { feeds: ['amtrak'], maxzoom: 15, version: 'v1' }

  function stubFetch(tiers: Record<string, unknown>) {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        const tier = /\/(_\w+)\/(tiles|style)\.json$/.exec(url)
        const body = url.endsWith('/index.json')
          ? [NYC, AMTRAK, ODD]
          : tier && tiers[tier[1]]
            ? tier[2] === 'tiles'
              ? tiers[tier[1]]
              : { modes: { metro: { width: 2, opacity: 1 } } }
            : null
        return Promise.resolve({ ok: body !== null, json: () => Promise.resolve(body) })
      }),
    )
  }

  async function freshModules() {
    vi.resetModules()
    localStorage.setItem(FLAG_KEY, '1')
    const service = (await import('./portolan-transit.service')).usePortolanTransitService()
    const connectivity = await import('@/lib/connectivity')
    return { service, connectivity }
  }

  const tileSources = (map: any) =>
    Object.keys(map.sources).filter((s: string) => s.startsWith('portolan-tiles-')).sort()

  afterEach(() => {
    localStorage.removeItem(FLAG_KEY)
    vi.unstubAllGlobals()
  })

  test('draws each tier from its own source and only an odd feed on its own', async () => {
    stubFetch({ _local: LOCAL, _intercity: INTERCITY })
    const { service } = await freshModules()
    const map = mountingMap()
    service.initializePortolanTransit(strategyFor(map))
    await sleep(50)

    expect(tileSources(map)).toEqual(['portolan-tiles-_intercity', 'portolan-tiles-_local', 'portolan-tiles-odd'])
    const local = map.sources['portolan-tiles-_local']
    expect(local.tiles[0]).toMatch(/\/_local\/\{z\}\/\{x\}\/\{y\}\.mvt\?v=v1&elevation=/)
    expect(local.maxzoom).toBe(18)
    expect(map.sources['portolan-tiles-_intercity'].maxzoom).toBe(15)
    expect(map.getLayer('portolan-ribbon-steady-_local')).toBeTruthy()
    expect(map.getLayer('portolan-ribbon-steady-_intercity')).toBeTruthy()
    service.teardownPortolanTransit()
  })

  test('mounts every feed on its own without merged tiers', async () => {
    stubFetch({})
    const { service } = await freshModules()
    const map = mountingMap()
    service.initializePortolanTransit(strategyFor(map))
    await sleep(50)

    expect(tileSources(map)).toEqual(['portolan-tiles-amtrak', 'portolan-tiles-nyc', 'portolan-tiles-odd'])
    service.teardownPortolanTransit()
  })

  test('falls back to per-feed pyramids offline when no region saved the tiers', async () => {
    stubFetch({ _local: LOCAL, _intercity: INTERCITY })
    const { service, connectivity } = await freshModules()
    const map = mountingMap()
    service.initializePortolanTransit(strategyFor(map))
    await sleep(50)
    expect(tileSources(map)).toContain('portolan-tiles-_local')

    connectivity.reportServerUnreachable()
    await sleep(250)
    expect(tileSources(map)).toEqual(['portolan-tiles-amtrak', 'portolan-tiles-nyc', 'portolan-tiles-odd'])

    connectivity.reportServerReachable()
    await sleep(250)
    expect(tileSources(map)).toEqual(['portolan-tiles-_intercity', 'portolan-tiles-_local', 'portolan-tiles-odd'])

    service.teardownPortolanTransit()
    connectivity._resetConnectivityForTests()
  })
})
