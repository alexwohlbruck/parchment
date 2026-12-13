import { describe, expect, it } from 'vitest'
import {
  immersiveZoomFromMaplibre,
  maplibreZoomFromImmersive,
  projectLngLat,
  unprojectPoint,
  zoomToFit,
} from './immersive-camera'

const viewport = { width: 900, height: 700 }
const charlotte = { lng: -80.843, lat: 35.227 }

describe('zoom conversion', () => {
  it('round-trips across whole and fractional zooms', () => {
    for (const zoom of [3, 9.2, 14, 15.5, 18.99]) {
      const immersive = immersiveZoomFromMaplibre(zoom, viewport.height)
      expect(maplibreZoomFromImmersive(immersive, viewport.height)).toBeCloseTo(zoom, 9)
    }
  })

  it('grows with the viewport, since the engine fits a fixed field of view', () => {
    expect(maplibreZoomFromImmersive(15, 1400)).toBeCloseTo(maplibreZoomFromImmersive(15, 700) + 1, 9)
  })

  it('scales twice as far from one whole zoom to the next', () => {
    expect(maplibreZoomFromImmersive(16, 700) - maplibreZoomFromImmersive(15, 700)).toBeCloseTo(1, 9)
  })
})

describe('projection', () => {
  const camera = { center: charlotte, zoom: 15, bearing: 0, pitch: 0 }

  it('puts the centre in the middle of the screen', () => {
    const point = projectLngLat(charlotte, { ...camera, bearing: 40, pitch: 50 }, viewport)!
    expect(point.x).toBeCloseTo(450, 6)
    expect(point.y).toBeCloseTo(350, 6)
  })

  it('draws north up, and east up once the map faces east', () => {
    const north = { lng: charlotte.lng, lat: charlotte.lat + 0.001 }
    const east = { lng: charlotte.lng + 0.001, lat: charlotte.lat }
    expect(projectLngLat(north, camera, viewport)!.y).toBeLessThan(350)
    const facingEast = projectLngLat(east, { ...camera, bearing: 90 }, viewport)!
    expect(facingEast.y).toBeLessThan(350)
    expect(facingEast.x).toBeCloseTo(450, 6)
  })

  it('shrinks the far side of a tilted map', () => {
    const tilted = { ...camera, pitch: 60 }
    const ahead = projectLngLat({ lng: charlotte.lng, lat: charlotte.lat + 0.002 }, tilted, viewport)!
    const behind = projectLngLat({ lng: charlotte.lng, lat: charlotte.lat - 0.002 }, tilted, viewport)!
    expect(350 - ahead.y).toBeLessThan(behind.y - 350)
  })

  it('unprojects what it projects', () => {
    const tilted = { ...camera, bearing: -35, pitch: 55 }
    for (const point of [{ x: 100, y: 600 }, { x: 800, y: 300 }, { x: 450, y: 200 }]) {
      const lngLat = unprojectPoint(point, tilted, viewport)!
      const back = projectLngLat(lngLat, tilted, viewport)!
      expect(back.x).toBeCloseTo(point.x, 6)
      expect(back.y).toBeCloseTo(point.y, 6)
    }
  })

  it('finds no ground above the horizon', () => {
    expect(unprojectPoint({ x: 450, y: 0 }, { ...camera, pitch: 85 }, viewport)).toBeNull()
  })
})

describe('zoomToFit', () => {
  it('fits a span exactly across the unpadded width', () => {
    const bounds = { minLng: -81, maxLng: -80, minLat: 35.2, maxLat: 35.2001 }
    const zoom = zoomToFit(bounds, viewport, { top: 0, bottom: 0, left: 0, right: 0 })
    const left = projectLngLat({ lng: -81, lat: 35.2 }, { center: { lng: -80.5, lat: 35.2 }, zoom, bearing: 0, pitch: 0 }, viewport)!
    expect(left.x).toBeCloseTo(0, 6)
  })
})
