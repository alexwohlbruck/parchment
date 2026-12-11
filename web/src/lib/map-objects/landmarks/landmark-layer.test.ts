import { expect, it, vi } from 'vitest'
import { eyeOf } from '@/lib/map/rendering/matrix'
import { LandmarkLayer } from './landmark-layer'
import { rememberedFills } from './landmark-tiles'
import { LANDMARK_FLAVOR } from './landmarks'
import { planCoverage } from './landmark-coverage'

const polygon = (id: number, offset = 0) => ({
  id,
  geometry: { type: 'Polygon', coordinates: [[[offset, 0], [offset + .00001, 0], [offset, .00001], [offset, 0]]] },
})

it('preserves whole-building containment across chunks and duplicate tile pieces', () => {
  const layer = new LandmarkLayer({
    id: 'landmarks',
    source: 'detail',
    sourceLayer: 'landmarks',
    modelUrl: file => file,
    onReplace: vi.fn(),
    flavor: LANDMARK_FLAVOR.light,
    buildings: [{ source: 'basemap', sourceLayer: 'building' }],
  }) as any
  layer.placements = [{ id: 'tower', model: 'tower', lng: 0, lat: 0, bearing: 0, scale: 1 }]
  layer.models.set('tower', {
    coverage: planCoverage({
      min: [-10, 0, -10], max: [10, 1, 10],
      primitives: [{
        position: new Float32Array([-10, 1, -10, 10, 1, -10, 10, 1, 10, -10, 1, 10]),
        index: new Uint16Array([0, 1, 2, 0, 2, 3]), node: -1,
      }],
    }),
  })
  const features = [...Array.from({ length: 150 }, (_, i) => polygon(i + 1)), polygon(151), polygon(151, 1)]
  layer.map = { querySourceFeatures: () => features }
  const work = layer.findContained()
  let result = work.next()
  let chunks = 0
  while (!result.done) { chunks++; result = work.next() }
  expect(chunks).toBeGreaterThan(3)
  expect(result.value.featureIds).toHaveLength(150)
  expect(result.value.featureIds).toContain(1)
  expect(result.value.featureIds).not.toContain(151)
})

it('finds the camera a perspective matrix projects from', () => {
  // A camera at (3, -4, 5) looking down -z, through a standard perspective.
  const [n, f] = [0.1, 100]
  const projection = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, -(f + n) / (f - n), -1, 0, 0, (-2 * f * n) / (f - n), 0]
  const view = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, -3, 4, -5, 1]
  const m = new Array(16).fill(0)
  for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) for (let k = 0; k < 4; k++) m[c * 4 + r] += projection[k * 4 + r] * view[c * 4 + k]

  const eye = eyeOf(m)
  expect(eye[0]).toBeCloseTo(3)
  expect(eye[1]).toBeCloseTo(-4)
  expect(eye[2]).toBeCloseTo(5)
})

it('hides the buildings once for a view, not once per model that lands', () => {
  vi.useFakeTimers()
  try {
    const onReplace = vi.fn()
    const layer = new LandmarkLayer({
      id: 'landmarks',
      source: 'detail',
      sourceLayer: 'landmarks',
      modelUrl: file => file,
      onReplace,
      flavor: LANDMARK_FLAVOR.light,
    }) as any
    layer.map = {}
    layer.invalidate = vi.fn()
    layer.placements = [
      { id: 'a', model: 'a', replaces: ['w1'] },
      { id: 'b', model: 'b', replaces: ['w2'] },
    ]
    layer.models.set('a', { batches: [] })
    layer.models.set('b', { batches: null, pending: null })

    layer.reportReplaced()
    expect(onReplace).not.toHaveBeenCalled()

    layer.models.get('b').batches = []
    layer.reportReplaced()
    expect(onReplace).toHaveBeenCalledTimes(1)
    expect(onReplace).toHaveBeenCalledWith({ refs: ['w1', 'w2'], featureIds: [] })
  } finally {
    vi.useRealTimers()
  }
})

it('stops waiting for a model that is slow or will not load', () => {
  vi.useFakeTimers()
  try {
    const onReplace = vi.fn()
    const layer = new LandmarkLayer({
      id: 'landmarks',
      source: 'detail',
      sourceLayer: 'landmarks',
      modelUrl: file => file,
      onReplace,
      flavor: LANDMARK_FLAVOR.light,
    }) as any
    layer.map = {}
    layer.invalidate = vi.fn()
    layer.placements = [
      { id: 'a', model: 'a', replaces: ['w1'] },
      { id: 'b', model: 'b', replaces: ['w2'] },
    ]
    layer.models.set('a', { batches: [] })
    layer.models.set('b', { batches: null, pending: null })

    layer.reportReplaced()
    vi.advanceTimersByTime(1500)
    expect(layer.invalidate).toHaveBeenCalled()
    layer.reportReplaced()
    expect(onReplace).toHaveBeenCalledWith({ refs: ['w1'], featureIds: [] })

    onReplace.mockClear()
    layer.models.get('b').failed = true
    layer.reportReplaced()
    expect(onReplace).not.toHaveBeenCalled() // same answer as before: nothing new to hide
  } finally {
    vi.useRealTimers()
  }
})

it('keeps the fills of landmarks that left the view, dropping the longest gone past the cap', () => {
  const fills = new Map(Array.from({ length: 70 }, (_, i) => [`gone${i}`, i]))
  fills.set('drawn', -1)
  const kept = rememberedFills(fills, new Set(['drawn']))
  expect(kept.size).toBe(65)
  expect(kept.has('drawn')).toBe(true)
  expect(kept.has('gone69')).toBe(true)
  expect(kept.has('gone5')).toBe(false)
  expect([...kept.keys()].at(-1)).toBe('drawn')
})

it('judges the ground a model was built on from the detailed DEM, not the coarse terrain drawn far off', () => {
  const layer = new LandmarkLayer({ id: 'landmarks', source: 'detail', sourceLayer: 'landmarks', modelUrl: file => file, onReplace: vi.fn(), flavor: LANDMARK_FLAVOR.light }) as any
  const landmark = { id: 'bridge', model: 'bridge', lng: 0, lat: 0, bearing: 0, scale: 1 }
  // Its feet follow a slope rising 4 m in 100 m southward, as the bare ground under them does.
  const rise = (z: number) => 20 + 0.04 * z
  const model = { contacts: Array.from({ length: 21 }, (_, i) => [0, rise(-500 + 50 * i), -500 + 50 * i]) }
  const detailed = (point: [number, number]) => rise(-point[1] * 110574)
  const coarse = { unfilled: () => 20 }
  let bare: (point: [number, number]) => number = () => NaN
  layer.bareAt = (point: [number, number]) => bare(point)

  const early = layer.modelGround(landmark, model, coarse)
  expect(early.follows).toBe(false)
  expect(layer.grounds.size).toBe(0)

  bare = detailed
  expect(layer.modelGround(landmark, model, coarse).follows).toBe(true)
  expect(layer.grounds.size).toBe(1)
})

it('skips zoomend invalidation inside the current gather zoom band and re-gathers when crossing a threshold', () => {
  const layer = new LandmarkLayer({
    id: 'landmarks',
    source: 'detail',
    sourceLayer: 'landmarks',
    modelUrl: file => file,
    onReplace: vi.fn(),
    flavor: LANDMARK_FLAVOR.light,
  }) as any
  let zoom = 15
  const landmarkFeature = {
    properties: {
      id: 'spire',
      model: 'spire.0123456789ab.glb',
      minzoom: 14,
      detail: 'spire-hi.abcdef012345.glb',
      detailzoom: 16,
      bearing: 0,
      scale: 1,
    },
    geometry: { type: 'Point', coordinates: [-73.99, 40.75] },
  }
  layer.map = {
    getZoom: () => zoom,
    querySourceFeatures: () => [landmarkFeature],
    getTerrain: () => null,
    triggerRepaint: vi.fn(),
  }
  layer.load = vi.fn()
  const drain = () => {
    const gen = layer.gatherSteps()
    while (!gen.next().done) {}
  }
  drain()
  expect(layer.gatherZoomLow).toBeCloseTo(13.7, 5)
  expect(layer.gatherZoomHigh).toBe(16)

  // Re-running gather at the same zoom with unchanged terrain/model reuses the placement object.
  const firstPlacement = layer.placements[0]
  drain()
  expect(layer.placements[0]).toBe(firstPlacement)

  // Crossing detail_zoom re-places with detailed=true and shifts the zoom band.
  zoom = 16.1
  drain()
  expect(layer.placements[0]).not.toBe(firstPlacement)
  expect(layer.placements[0].detailed).toBe(true)
  expect(layer.gatherZoomLow).toBeCloseTo(15.7, 5)
  expect(layer.gatherZoomHigh).toBe(Infinity)
})
