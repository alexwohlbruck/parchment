import { beforeAll, beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { nextTick, reactive, ref } from 'vue'
import { LngLat } from 'maplibre-gl'
import type { Waypoint } from '@/types/map.types'

const router = vi.hoisted(() => ({
  route: null as unknown as { path: string; query: Record<string, unknown> },
  replace: null as unknown as ReturnType<typeof import('vitest').vi.fn>,
}))

vi.mock('vue-router', () => ({
  useRoute: () => router.route,
  useRouter: () => ({ replace: router.replace }),
}))
vi.mock('@/lib/api', () => ({ api: { post: vi.fn(), get: vi.fn() } }))
vi.mock('@/services/device/geolocation.service', () => ({
  useGeolocationService: () => ({
    coords: ref({ latitude: 40.7, longitude: -74, heading: null, speed: null }),
    isSupported: ref(true),
    resume: vi.fn(),
  }),
}))
vi.mock('@/services/device/orientation.service', () => ({
  useOrientationService: () => ({
    heading: ref(null),
    headingAccuracy: ref(null),
  }),
}))
vi.mock('@/services/search/geocoding.service', () => ({
  useGeocodingService: () => ({
    reverseGeocode: vi.fn().mockResolvedValue({ results: [] }),
  }),
}))
vi.mock('@/services/place/place.service', () => ({
  usePlaceService: () => ({ lookupPlaceById: vi.fn().mockResolvedValue(null) }),
}))
vi.mock('@/services/transit/portolan/portolan-bullets.service', () => ({
  withCuratedTripColors: async (trips: unknown) => trips,
}))
vi.mock('@/services/offline/offline-engine.service', () => ({
  hasOfflineRegions: () => false,
  planOffline: vi.fn(),
}))

import { api } from '@/lib/api'
import { useDirectionsService } from '@/services/directions/directions.service'
import { useDirectionsStore } from '@/stores/directions/directions.store'

const settle = async () => {
  for (let i = 0; i < 12; i++) {
    await nextTick()
    await Promise.resolve()
  }
}

const at = (lat: number, lng: number): Waypoint =>
  ({ lngLat: new LngLat(lng, lat), place: null }) as Waypoint

let service: ReturnType<typeof useDirectionsService>
let store: ReturnType<typeof useDirectionsStore>

beforeAll(async () => {
  localStorage.clear()
  sessionStorage.clear()
  setActivePinia(createPinia())
  router.replace = vi.fn(() => Promise.resolve())
  router.route = reactive({
    path: '/directions',
    query: {
      wp: ['40.700000,-74.000000,Home', '40.800000,-73.900000,Office'],
      mode: 'walking',
    },
  })
  vi.mocked(api.post).mockResolvedValue({
    data: { trips: [], metadata: { providers: ['test'] } },
  })
  store = useDirectionsStore()
  service = useDirectionsService()
  await settle()
})

beforeEach(() => {
  vi.mocked(api.post).mockClear()
  router.replace.mockClear()
})

describe('directions service', () => {
  test('a shared link fills the waypoints and mode, then plans once', () => {
    expect(store.selectedMode).toBe('walking')
    expect(store.waypoints.map(w => w.place?.name?.value)).toEqual([
      'Home',
      'Office',
    ])
    expect(store.waypoints[0].place?.id).toBe('shared-wp-0')
    expect(store.trips?.request.waypoints.map(w => w.name)).toEqual([
      'Home',
      'Office',
    ])
  })

  test('a trip with a stop plans its first leg and waits to be told when the rider leaves the stop', async () => {
    service.setWaypoints([at(1, 2), at(3, 4), at(5, 6)])
    await settle()
    expect(api.post).toHaveBeenCalledTimes(1)
    const [url, body, config] = vi.mocked(api.post).mock.calls[0] as [
      string,
      Record<string, any>,
      Record<string, unknown>,
    ]
    expect(url).toBe('/directions/')
    expect(config.timeout).toBe(30_000)
    expect(body.waypoints).toEqual([
      { location: { lat: 1, lng: 2 }, type: 'origin', label: '', address: undefined },
      { location: { lat: 3, lng: 4 }, type: 'destination', label: '', address: undefined },
    ])
    expect(body.selectedMode).toBe('walking')
    expect(body.availableVehicles).toEqual([])
    expect(body.requestId).toMatch(/^frontend-\d+-[a-z0-9]+$/)
    expect(body).not.toHaveProperty('preferredDepartureTime')
    expect(body).not.toHaveProperty('sortPreference')
    expect(body).not.toHaveProperty('heldVehicle')
    expect(store.legPlans.map(leg => leg.status)).toEqual(['failed', 'waiting'])
  })

  test('the leg after a stop is planned leaving now, holding nothing, once the rider sets off', async () => {
    service.leaveNow(1)
    await settle()
    expect(api.post).toHaveBeenCalledTimes(1)
    const body = vi.mocked(api.post).mock.calls[0][1] as Record<string, any>
    expect(body.waypoints.map((wp: any) => wp.location)).toEqual([{ lat: 3, lng: 4 }, { lat: 5, lng: 6 }])
    expect(body.heldVehicle).toBeNull()
    expect(body).not.toHaveProperty('preferredDepartureTime')
  })

  test('the same inputs are not planned twice, and a new mode is', async () => {
    await service.getDirections()
    expect(api.post).not.toHaveBeenCalled()
    store.selectedMode = 'driving'
    await settle()
    // Both legs: the second is no longer waiting, since the rider set off.
    expect(vi.mocked(api.post).mock.calls.map(([, body]) => (body as any).selectedMode))
      .toEqual(['driving', 'driving'])
  })

  test('the latest plan is cached under its request without the volatile fields', () => {
    const entry = JSON.parse(sessionStorage.getItem('parchment:last-plan')!)
    const key = JSON.parse(entry.key)
    expect(key).not.toHaveProperty('requestId')
    expect(key).not.toHaveProperty('availableVehicles')
    expect(key.selectedMode).toBe('driving')
    expect(key.waypoints).toHaveLength(2)
    expect(entry.response.trips).toEqual([])
  })

  test('a departure time is sent and the inputs are mirrored into the url', async () => {
    store.departureTime = '2026-06-12T18:00:00Z'
    service.setWaypoints([at(10, 20), at(30, 40)])
    await settle()
    expect(vi.mocked(api.post).mock.calls.at(-1)![1]).toMatchObject({
      preferredDepartureTime: '2026-06-12T18:00:00Z',
    })
    expect(router.replace).toHaveBeenLastCalledWith({
      query: {
        wp: ['10.000000,20.000000', '30.000000,40.000000'],
        mode: 'driving',
        depart: '2026-06-12T18:00:00Z',
      },
    })
  })

  test('fewer than two located waypoints clears the plan without a request', async () => {
    service.clearWaypoints()
    await settle()
    expect(api.post).not.toHaveBeenCalled()
    expect(store.trips).toBeFalsy()
  })

  test('the current-location waypoint sits at the given point', () => {
    const wp = service.currentLocationWaypoint(7, 8)
    expect(wp.lngLat).toMatchObject({ lat: 7, lng: 8 })
    expect(wp.place).toMatchObject({
      id: 'current-location',
      name: { value: 'Current location' },
      placeType: { value: 'current_location' },
    })
    expect(service.getCurrentLocationWaypoint()?.lngLat).toMatchObject({
      lat: 40.7,
      lng: -74,
    })
  })
})
