import { describe, expect, it } from 'vitest'
import { LocateFlySpeed, MapEngine } from '@/types/map.types'
import {
  formatCameraReadout,
  boundsOfPoints,
  formatCameraReadoutText,
  isRotatedOrPitched,
  locateMove,
  resolveMapEngine,
  zoomChanged,
  resolveMapCenter,
} from './map-camera'

describe('resolveMapCenter', () => {
  it('reads arrays and lng/lat or lon/lat objects', () => {
    expect(resolveMapCenter([1, 2])).toEqual([1, 2])
    expect(resolveMapCenter({ lng: 3, lat: 4 })).toEqual([3, 4])
    expect(resolveMapCenter({ lon: 5, lat: 6 })).toEqual([5, 6])
  })

  it('falls back to the origin for anything else', () => {
    expect(resolveMapCenter(null)).toEqual([0, 0])
  })
})

describe('formatCameraReadout', () => {
  const camera = {
    center: { lng: -74.0059731, lat: 40.7127753 },
    zoom: 14.5234,
    pitch: 45,
    bearing: -17.345,
  }

  it('orders coordinates lat, lng and rounds each field', () => {
    expect(formatCameraReadout(camera)).toEqual({
      coordinates: '40.71278, -74.00597',
      zoom: '14.52',
      pitch: '45.0°',
      bearing: '-17.3°',
    })
  })

  it('joins the fields into one copyable line', () => {
    expect(formatCameraReadoutText(camera)).toBe(
      '40.71278, -74.00597 · z 14.52 · pitch 45.0° · bearing -17.3°',
    )
  })
})

describe('boundsOfPoints', () => {
  it('boxes the corners of a rotated view', () => {
    const corners = [{ lat: 40.8, lng: -74 }, { lat: 40.9, lng: -73.9 }, { lat: 40.7, lng: -73.95 }, { lat: 40.75, lng: -73.8 }]
    expect(boundsOfPoints(corners)).toEqual({ north: 40.9, south: 40.7, east: -73.8, west: -74 })
  })
})

describe('isRotatedOrPitched', () => {
  it('ignores half a degree either way', () => {
    expect(isRotatedOrPitched(0.5, -0.5)).toBe(false)
    expect(isRotatedOrPitched(-0.6, 0)).toBe(true)
    expect(isRotatedOrPitched(0, 30)).toBe(true)
  })
})

describe('zoomChanged', () => {
  it('needs a previous zoom and more than a hundredth of a level', () => {
    expect(zoomChanged(null, 12)).toBe(false)
    expect(zoomChanged(12, 12.005)).toBe(false)
    expect(zoomChanged(12, 11.9)).toBe(true)
  })
})

describe('locateMove', () => {
  const at = { lng: -73.99, lat: 40.75 }
  const camera = { center: [-73.99, 40.75], zoom: 16 }

  it('jumps when set to instant', () => {
    expect(locateMove(LocateFlySpeed.INSTANT, at)).toEqual({ fly: false, camera })
  })

  it('flies for a fixed time when fast or normal', () => {
    expect(locateMove(LocateFlySpeed.FAST, at)).toEqual({ fly: true, camera: { ...camera, duration: 500 } })
    expect(locateMove(LocateFlySpeed.NORMAL, at)).toEqual({ fly: true, camera: { ...camera, duration: 1500 } })
  })

  it('leaves the pace to the engine when slow', () => {
    expect(locateMove(LocateFlySpeed.SLOW, at)).toEqual({ fly: true, camera })
  })

  it('flies at normal speed for an unknown setting', () => {
    for (const speed of ['warp', 'toString']) {
      expect(locateMove(speed as LocateFlySpeed, at)).toEqual({ fly: true, camera: { ...camera, duration: 1500 } })
    }
  })
})

describe('resolveMapEngine', () => {
  it('falls back to MapLibre without access to Mapbox', () => {
    expect(resolveMapEngine(MapEngine.MAPBOX, false, true, false)).toBe(MapEngine.MAPLIBRE)
    expect(resolveMapEngine(MapEngine.MAPBOX, true, true, false)).toBe(MapEngine.MAPBOX)
    expect(resolveMapEngine(MapEngine.MAPLIBRE, false, false, false)).toBe(MapEngine.MAPLIBRE)
  })

  it('falls back to MapLibre where ImmersiveMap cannot run', () => {
    expect(resolveMapEngine(MapEngine.IMMERSIVE, true, false, false)).toBe(MapEngine.MAPLIBRE)
    expect(resolveMapEngine(MapEngine.IMMERSIVE, false, true, false)).toBe(MapEngine.IMMERSIVE)
  })
  it('falls back to MapLibre where Ressel cannot run', () => {
    expect(resolveMapEngine(MapEngine.RESSEL, true, true, false)).toBe(MapEngine.MAPLIBRE)
    expect(resolveMapEngine(MapEngine.RESSEL, false, false, true)).toBe(MapEngine.RESSEL)
  })
})
