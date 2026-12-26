import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const { push, resolveRouteRef } = vi.hoisted(() => ({ push: vi.fn(), resolveRouteRef: vi.fn() }))
vi.mock('@/router', () => ({ default: { push }, AppRoute: {} }))
vi.mock('@/lib/api', () => ({ api: { defaults: { baseURL: 'https://api.test' } } }))
vi.mock('@/services/transit/portolan/portolan-routes.service', () => ({ resolveRouteRef }))

import { ResselStrategy } from '@/services/map/strategies/ressel-strategy'
import { mapEventBus } from '@/lib/event-bus'
import { AppRoute } from '@/router/app-route'
import { usePortolanTransitService } from '@/services/layers/features/portolan/portolan-transit.service'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { MapEngine, MapProjection, MapTheme, ShadowMode, type MapSettings } from '@/types/map.types'
import type { ResselHit, ResselModule } from '@/types/ressel.types'

const FLAG_KEY = 'parchment.portolan-transit'
const at = { lon: -73.99, lat: 40.75 }
const settings = {
  engine: MapEngine.RESSEL, camera: { center: [at.lon, at.lat], zoom: 14 }, theme: MapTheme.LIGHT, mapStyle: 'charlotte',
  projection: MapProjection.MERCATOR, shadows: ShadowMode.OFF,
} as unknown as MapSettings
const station: ResselHit = { kind: 'station', key: 'node/7', name: 'Times Sq', source: 'transit', at, osm: { type: 'node', id: '7' } }
const bullet: ResselHit = { kind: 'line', key: 'f3:2', source: 'transit', at, properties: { route: '2', token: 'f3:2', mode: 'metro', feed: 'mta' } }
const place: ResselHit = { kind: 'place', key: 'node/1', name: 'Café', at, osm: { type: 'node', id: '1' } }

async function start({ hasTransit = true, hasTime = false } = {}) {
  const listeners = new Map<string, (event: any) => void>()
  const transit = { show: vi.fn(), focus: vi.fn(), token: vi.fn((): string | undefined => 'f3:2'), draw: vi.fn(), refresh: vi.fn(), remove: vi.fn() }
  const map = {
    camera: { state: { center: at, zoom: 14, bearing: 0, pitch: 0 }, setCovered: vi.fn() },
    on: (event: string, listener: (event: any) => void) => { listeners.set(event, listener); return () => {} },
    setLook: vi.fn(async (_look: any) => {}),
    destroy: vi.fn(),
    ...(hasTransit && { transit: vi.fn(() => transit) }),
    ...(hasTime && { time: { set: vi.fn(async () => true) } }),
  }
  const strategy = new ResselStrategy(document.createElement('div'), {
    module: { Ressel: { open: async () => map } } as unknown as ResselModule,
    settings: { ...settings }, imagery: [], tileRoot: 'https://api.test/proxy/barrelman', snapBearings: () => [], onFailure: vi.fn(),
  })
  await vi.waitFor(() => expect(strategy.mapInstance.engine).toBeTruthy())
  const service = usePortolanTransitService()
  service.initializePortolanTransit(strategy)
  return { map, transit, strategy, service, tap: (...hits: ResselHit[]) => listeners.get('tap')!({ hits, at, screen: { x: 1, y: 2 }, pointer: 'mouse' }), fire: (event: string) => listeners.get(event)!({}) }
}

const clicked = vi.fn()

beforeEach(() => {
  setActivePinia(createPinia())
  localStorage.setItem(FLAG_KEY, '1')
  vi.stubGlobal('fetch', async () => new Response(null, { status: 404 }))
  resolveRouteRef.mockResolvedValue({ feedId: '5', routeId: '2' })
  mapEventBus.on('click', clicked)
})

afterEach(() => {
  const service = usePortolanTransitService()
  service.setNetworkDim(false)
  service.setServiceTime(null)
  service.setClassVisibility({ bus: true })
  service.setStopService('test', null)
  service.setIsolatedRouteStops(null)
  service.setIsolatedRouteGeometry(null)
  service.teardownPortolanTransit()
  mapEventBus.off('click', clicked)
  localStorage.removeItem(FLAG_KEY)
  vi.clearAllMocks()
  vi.unstubAllGlobals()
})

describe('the transit network on Ressel', () => {
  test('is opened on the app server\'s tiles and shown', async () => {
    const { map, transit, service } = await start()
    expect(map.transit).toHaveBeenCalledWith({ tiles: 'https://api.test/proxy/portolan', visible: false })
    expect(transit.show).toHaveBeenCalledOnce()
    expect(transit.show).toHaveBeenCalledWith(expect.objectContaining({ visible: true, network: 'full', at: null, legs: null, boards: null }))
    expect(service.portolanTransitActive()).toBe(true)
    expect(transit.focus).not.toHaveBeenCalled()
  })

  test('is not there on a module that cannot draw it', async () => {
    const { service } = await start({ hasTransit: false })
    expect(service.portolanTransitActive()).toBe(false)
    expect(service.portolanRouteToken('2')).toBeNull()
  })

  test('shows the hour and the modes asked for', async () => {
    const { transit, service } = await start()
    service.setServiceTime(new Date(2026, 11, 27, 9, 30))
    expect(transit.show).toHaveBeenLastCalledWith(expect.objectContaining({ at: { day: 6, hour: 9 }, now: { day: 6, hour: 9 } }))
    service.setClassVisibility({ bus: false })
    const { modes } = transit.show.mock.lastCall![0]
    expect(modes).toContain('metro')
    expect(modes).not.toContain('bus')
  })

  test('leaves the hour to an engine that knows the time, and still draws every line for full service', async () => {
    const { transit, service } = await start({ hasTime: true })
    service.setServiceTime(new Date(2026, 11, 27, 9, 30))
    expect(transit.show).toHaveBeenLastCalledWith(expect.objectContaining({ at: 'time', now: 'time' }))
    service.setServiceTime(null)
    expect(transit.show).toHaveBeenLastCalledWith(expect.objectContaining({ at: null, now: 'time' }))
  })

  test('brings one line forward, along today\'s path', async () => {
    const { transit, service } = await start()
    expect(service.portolanRouteToken('2', [[-73.99, 40.75]])).toBe('f3:2')
    service.setIsolatedRoute('f3:2')
    expect(transit.focus).toHaveBeenLastCalledWith({ route: 'f3:2' })
    service.setIsolatedRouteStops([[-73.99, 40.75]])
    service.setIsolatedRouteGeometry([[-73.99, 40.75], [-73.98, 40.76]], 'ee352e')
    expect(transit.focus).toHaveBeenLastCalledWith({
      route: 'f3:2', stops: [[-73.99, 40.75]], path: [[-73.99, 40.75], [-73.98, 40.76]], color: '#EE352E',
    })
    service.setIsolatedRoute(null)
    expect(transit.focus).toHaveBeenLastCalledWith(null)
  })

  test('steps back behind a trip and keeps the stops of its legs', async () => {
    const { transit, service } = await start()
    const legs = [{ routes: ['f3:2'], stops: [[-73.99, 40.75]] as [number, number][] }]
    service.setNetworkDim(true)
    service.setTripLegs(legs)
    expect(transit.show).toHaveBeenLastCalledWith(expect.objectContaining({ network: 'faint', legs }))
    service.setNetworkHidden(true)
    expect(transit.show).toHaveBeenLastCalledWith(expect.objectContaining({ visible: false }))
    service.setNetworkHidden(false)
  })

  test('hears the departure boards, and nothing twice', async () => {
    const { transit, service } = await start()
    service.setStopService('test', new Map([['631', new Set(['4', '6'])]]))
    expect(transit.show).toHaveBeenLastCalledWith(expect.objectContaining({ boards: { 631: ['4', '6'] } }))
    const calls = transit.show.mock.calls.length
    service.setStopService('test', new Map([['631', new Set(['4', '6'])]]))
    expect(transit.show).toHaveBeenCalledTimes(calls)
  })

  test('draws a line no tile has, without names too long for a bullet', async () => {
    const { transit, service } = await start()
    const bullets = [{ label: 'B', color: 'ff6319' }, { label: 'Regional Express' }]
    service.setDrawnRoutes([{ color: null, coordinates: [[0, 0], [1, 1]], stops: [{ name: 'A St', lng: 0, lat: 0, bullets }] }])
    expect(transit.draw).toHaveBeenLastCalledWith([{
      color: '#007CBF', path: [[0, 0], [1, 1]], stops: [{ name: 'A St', at: [0, 0], lines: [{ label: 'B', color: '#FF6319' }] }],
    }])
  })

  test('opens the place of a station, with its whole interchange', async () => {
    const { tap } = await start()
    tap(station, bullet)
    expect(push).toHaveBeenCalledExactlyOnceWith({ name: AppRoute.PLACE, params: { type: 'node', id: '7' }, query: { complex: '1' } })
    expect(clicked).not.toHaveBeenCalled()
    tap({ ...station, key: 'f-dr5r-mta:631', osm: undefined })
    expect(push).toHaveBeenLastCalledWith(expect.objectContaining({ params: { provider: 'transitland', placeId: 'f-dr5r-mta:631' } }))
  })

  test('opens the line of a bullet', async () => {
    const { tap } = await start()
    tap(bullet)
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith({ name: AppRoute.TRANSIT_ROUTE, params: { feedId: '5', routeId: '2' } }))
    expect(resolveRouteRef).toHaveBeenCalledWith({ routeId: '2', mode: 'metro', lat: at.lat, lng: at.lon, key: 'mta|f3:2' })
    expect(clicked).not.toHaveBeenCalled()
  })

  test('leaves other taps to the map: on a line, on a place above, or while a tool listens', async () => {
    const { tap } = await start()
    tap({ ...bullet, along: 120 })
    tap(place, station)
    useMapToolsStore().rawClickCapture = true
    tap(station)
    expect(push).not.toHaveBeenCalled()
    expect(clicked).toHaveBeenCalledTimes(3)
  })

  test('takes the place of the map\'s own stops, not of the airports', async () => {
    const { map, strategy } = await start()
    strategy.setBasemapTransitPoisVisible(false)
    await vi.waitFor(() => expect(map.setLook.mock.lastCall![0].show.names).toMatchObject({ transport: false, airports: true }))
    strategy.setTransitLabels(true)
    strategy.setBasemapTransitPoisVisible(true)
    await vi.waitFor(() => expect(map.setLook.mock.lastCall![0].show.names).toMatchObject({ transport: true, airports: true }))
  })

  test('says when the map has settled, for lines whose tiles came late', async () => {
    const { strategy, fire } = await start()
    const idle = vi.fn()
    strategy.mapInstance.on('idle', idle)
    fire('settled')
    expect(idle).toHaveBeenCalledOnce()
  })

  test('goes when another engine takes over', async () => {
    const { transit, service, tap } = await start()
    const listeners = { on: vi.fn(), off: vi.fn() }
    const mapInstance = { ...listeners, isStyleLoaded: () => false, getLayer: () => undefined, getSource: () => undefined } as any
    service.initializePortolanTransit({ mapInstance, options: { ...settings, engine: MapEngine.MAPLIBRE } } as any)
    expect(transit.remove).toHaveBeenCalledOnce()
    service.portolanRouteToken('2', [[-73.99, 40.75]])
    expect(transit.token).not.toHaveBeenCalled()
    tap(station)
    expect(push).not.toHaveBeenCalled()

    await start()
    expect(listeners.off).toHaveBeenCalled()
  })

  test('goes when the layer is switched off, and hears no more taps', async () => {
    const { transit, service, tap } = await start()
    service.teardownPortolanTransit()
    expect(transit.remove).toHaveBeenCalledOnce()
    expect(service.portolanTransitActive()).toBe(false)
    tap(station)
    expect(push).not.toHaveBeenCalled()
  })
})
