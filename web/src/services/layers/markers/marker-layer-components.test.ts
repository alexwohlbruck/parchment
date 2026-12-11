import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/services/map/marker-components', () => ({
  markerComponent: (key: string) => ({ name: key }),
}))
vi.mock('@/services/directions/directions.service', () => ({
  useDirectionsService: () => ({}),
}))
vi.mock('@/composables/friends/useFriendLocations', () => ({
  useFriendLocations: () => ({ locations: { value: [] } }),
}))
vi.mock('@/router', () => ({ default: { push: vi.fn() } }))

import { TrackerLocationsLayer } from './tracker-locations-layer'
import { DeviceLocationsLayer } from './device-locations-layer'
import { WaypointsLayer } from './waypoints-layer'
import { TripStopsLayer } from './trip-stops-layer'
import { TripInstructionsLayer } from './trip-instructions-layer'
import {
  RouteBuilderLayer,
  RouteBuilderTurnaroundLayer,
} from './route-builder-layer'

const drawn = (layer: unknown) =>
  (layer as { component: { name: string } }).component.name

describe('marker layers', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it.each([
    ['tracker', () => new TrackerLocationsLayer()],
    ['device', () => new DeviceLocationsLayer()],
    ['waypoint', () => new WaypointsLayer()],
    ['waypoint', () => new TripStopsLayer()],
    ['instructionPoint', () => new TripInstructionsLayer()],
    ['routeBuilderWaypoint', () => new RouteBuilderLayer()],
    ['routeBuilderTurnaround', () => new RouteBuilderTurnaroundLayer()],
  ])('draws the %s marker', (key, build) => {
    expect(drawn(build())).toBe(key)
  })
})
