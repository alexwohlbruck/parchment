import { describe, it, expect } from 'vitest'
import { canvasContentBounds, savedCamera } from './canvas-view'
import { annotation } from '@/test/fixtures/canvas/annotation-fixtures'
import type { CanvasDataLayer } from '@/types/canvas.types'

const dataLayer = (over: Partial<CanvasDataLayer> = {}): CanvasDataLayer => ({
  id: 'cl-1',
  kind: 'data',
  name: 'Parks',
  visible: true,
  render: 'points',
  data: {
    type: 'FeatureCollection',
    features: [
      { type: 'Feature', geometry: { type: 'Point', coordinates: [10, 20] }, properties: {} },
    ],
  },
  ...over,
})

describe('canvasContentBounds', () => {
  it('frames marks and inline data together', () => {
    const bounds = canvasContentBounds({
      annotations: [annotation({ tool: 'pin', positions: [[-5, -5]] })],
      layers: [dataLayer()],
    })
    expect(bounds).toEqual({ minLng: -5, minLat: -5, maxLng: 10, maxLat: 20 })
  })

  it('leaves out hidden marks, hidden layers and remote data', () => {
    const bounds = canvasContentBounds({
      annotations: [
        annotation({ tool: 'pin', positions: [[1, 1]] }),
        annotation({ id: 'b', tool: 'pin', positions: [[50, 50]], visible: false }),
      ],
      layers: [dataLayer({ visible: false }), dataLayer({ id: 'cl-2', url: 'https://x' })],
    })
    expect(bounds).toEqual({ minLng: 1, minLat: 1, maxLng: 1, maxLat: 1 })
  })

  it('is null for an empty canvas', () => {
    expect(canvasContentBounds({ annotations: [], layers: [] })).toBeNull()
  })
})

describe('savedCamera', () => {
  it('rounds the view and drops a flat, north-up bearing and pitch', () => {
    expect(
      savedCamera({ center: { lng: -122.4194157, lat: 37.7749295 }, zoom: 12.3456, bearing: 0, pitch: 0 }),
    ).toEqual({ center: [-122.419416, 37.77493], zoom: 12.35 })
  })

  it('keeps a tilted view tilted', () => {
    expect(savedCamera({ center: [0, 0], zoom: 3, bearing: 33.33, pitch: 45 })).toMatchObject({
      bearing: 33.3,
      pitch: 45,
    })
  })
})
