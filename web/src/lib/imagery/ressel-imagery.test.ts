import { expect, it } from 'vitest'
import { resselImagery } from '@/lib/imagery/ressel-imagery'

it('keeps the order, the limits, the colours and the credit, and leaves out what the engine cannot draw', () => {
  const tiles = ['https://photos/{z}/{x}/{y}']
  expect(resselImagery([
    { id: 'mesh', kind: '3d-tiles', url: 'https://mesh' },
    { id: 'near', kind: 'raster', source: { type: 'raster', tiles, tileSize: 256, minzoom: 13, maxzoom: 18, bounds: [-125, 24, -66, 50], attribution: 'Survey' }, paint: { 'raster-opacity': 0.8, 'raster-brightness-max': 0.9 } },
    { id: 'described', kind: 'raster', source: { type: 'raster', url: 'https://photos/tiles.json' } },
    { id: 'far', kind: 'raster', source: { type: 'raster', tiles } },
  ])).toEqual([
    { tiles, tileSize: 256, minZoom: 13, maxZoom: 18, bounds: { west: -125, south: 24, east: -66, north: 50 }, credit: 'Survey', tone: { opacity: 0.8, brightness: [0, 0.9] } },
    { tiles, tileSize: 512 },
  ])
})
