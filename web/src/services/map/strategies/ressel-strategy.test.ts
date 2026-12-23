import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ResselStrategy } from '@/services/map/strategies/ressel-strategy'
import { mapEventBus } from '@/lib/event-bus'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { MapProjection, MapTheme, ShadowMode, type MapEvents, type MapSettings } from '@/types/map.types'
import type { ResselCameraState, ResselHit, ResselMap, ResselModule, ResselOptions } from '@/types/ressel.types'

const at = { lng: -80.84, lat: 35.22 }
const cafe: ResselHit = { kind: 'place', key: 'node/12', name: 'Café', at, osm: { type: 'node', id: '12' } }
const settings = {
  camera: { center: [at.lng, at.lat], zoom: 14, bearing: 0, pitch: 0 },
  theme: MapTheme.LIGHT,
  mapStyle: 'charlotte',
  projection: MapProjection.MERCATOR,
  shadows: ShadowMode.OFF,
} as unknown as MapSettings

function fakeEngine() {
  const listeners = new Map<string, (event: any) => void>()
  let state: ResselCameraState = { center: at, zoom: 14, bearing: 0, pitch: 0 }
  let options!: ResselOptions
  const marker = { at, set: vi.fn(), on: vi.fn(() => () => {}), remove: vi.fn() }
  const map = {
    camera: {
      get state() { return state },
      covered: { top: 0, right: 0, bottom: 0, left: 0 },
      jump: vi.fn(to => { state = { ...state, ...to } }),
      ease: vi.fn(),
      show: vi.fn(),
      setCovered: vi.fn(),
    },
    on: vi.fn((event, listener) => { listeners.set(event, listener); return () => {} }),
    setLook: vi.fn(),
    setLanguage: vi.fn(),
    attach: vi.fn(() => marker),
    toScreen: vi.fn(() => null),
    toPlace: vi.fn(() => null),
    visibleArea: vi.fn(() => ({ west: 1, south: 2, east: 3, north: 4 })),
    resize: vi.fn(),
    destroy: vi.fn(),
  } satisfies ResselMap
  const module: ResselModule = {
    open: vi.fn(async (_canvas, given) => {
      options = given
      return map
    }),
  }
  return {
    module,
    map,
    marker,
    options: () => options,
    fire: (event: string, data: unknown) => listeners.get(event)!(data),
    turn: (bearing: number, cause: string) => {
      state = { ...state, bearing }
      listeners.get('camera')!({ camera: state, cause })
    },
  }
}

const create = (module: ResselModule, onFailure = vi.fn()) =>
  new ResselStrategy(document.createElement('div'), {
    module, settings: { ...settings }, tileRoot: 'https://api.test/proxy/barrelman', language: 'de', onFailure,
  })

const stops: (() => void)[] = []
function heard<K extends keyof MapEvents>(event: K) {
  const listener = vi.fn()
  mapEventBus.on(event, listener)
  stops.push(() => mapEventBus.off(event, listener))
  return listener
}

beforeEach(() => {
  setActivePinia(createPinia())
  vi.useFakeTimers()
})

afterEach(() => {
  for (const stop of stops.splice(0)) stop()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('ResselStrategy', () => {
  it('asks for tiles through the app server', async () => {
    const engine = fakeEngine()
    const fetched = vi.fn(async () => new Response())
    vi.stubGlobal('fetch', fetched)
    create(engine.module)

    await engine.options().fetch('detail/15/1/2')

    expect(fetched).toHaveBeenCalledWith('https://api.test/proxy/barrelman/detail/15/1/2', undefined)
    expect(engine.options().language).toEqual(['de', 'local'])
  })

  it('opens the place under a tap, and passes a bare tap on', async () => {
    const engine = fakeEngine()
    const clicked = heard('click')
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    const tap = { at, screen: { x: 5, y: 6 } }

    engine.fire('tap', { ...tap, hits: [{ kind: 'building', key: 'b', at }, cafe] })
    engine.fire('tap', { ...tap, hits: [] })

    expect(clicked.mock.calls.map(([event]) => event)).toEqual([
      { lngLat: at, point: { x: 5, y: 6 }, poi: { poiType: 'node', osmId: '12', name: 'Café' } },
      { lngLat: at, point: { x: 5, y: 6 } },
    ])
  })

  it('leaves places alone while a tool takes the raw click', async () => {
    const engine = fakeEngine()
    const clicked = heard('click')
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)
    useMapToolsStore().rawClickCapture = true

    engine.fire('tap', { at, screen: { x: 5, y: 6 }, hits: [cafe] })

    expect(clicked.mock.calls[0][0]).not.toHaveProperty('poi')
  })

  it('reports the end of a turn only when a person made it', async () => {
    const engine = fakeEngine()
    const rotated = heard('rotateend')
    const ended = heard('moveend')
    create(engine.module)
    await vi.advanceTimersByTimeAsync(0)

    engine.turn(10, 'animation')
    await vi.advanceTimersByTimeAsync(200)
    expect(ended).toHaveBeenCalledOnce()
    expect(rotated).not.toHaveBeenCalled()

    engine.turn(20, 'person')
    engine.turn(30, 'person')
    await vi.advanceTimersByTimeAsync(200)
    expect(ended).toHaveBeenCalledTimes(2)
    expect(rotated).toHaveBeenCalledOnce()
  })

  it('hands the engine markers placed before and after it starts, and takes them back', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    strategy.addMarker('early', at)
    await vi.advanceTimersByTimeAsync(0)
    strategy.addMarker('late', at)
    expect(engine.map.attach).toHaveBeenCalledTimes(2)

    strategy.setMarkerLngLat('early', { lng: 1, lat: 2 })
    expect(engine.marker.set).toHaveBeenCalledWith({ at: { lng: 1, lat: 2 } })

    strategy.destroy()
    expect(engine.marker.remove).toHaveBeenCalledTimes(2)
    expect(engine.map.destroy).toHaveBeenCalledOnce()
  })

  it('keeps a camera move and a look change made while the engine loads', async () => {
    const engine = fakeEngine()
    const strategy = create(engine.module)
    strategy.jumpTo({ zoom: 9 })
    strategy.setMapTheme(MapTheme.DARK)
    await vi.advanceTimersByTimeAsync(0)

    expect(engine.map.camera.jump).toHaveBeenCalledWith(expect.objectContaining({ zoom: 9 }))
    expect(engine.map.setLook).toHaveBeenLastCalledWith(expect.objectContaining({ dark: true }))
  })

  it('says so when the engine cannot start, unless the map is already gone', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    const broken: ResselModule = { open: () => Promise.reject(new Error('no WebGL2')) }
    const onFailure = vi.fn()
    create(broken, onFailure)
    create(broken, onFailure).destroy()
    await vi.advanceTimersByTimeAsync(0)

    expect(onFailure).toHaveBeenCalledOnce()
  })
})
