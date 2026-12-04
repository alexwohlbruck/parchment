import { describe, expect, test } from 'vitest'
import type { Place } from '@/types/place.types'
import { EMPTY_PLACE_POLYGON_GEOJSON } from '@/lib/layers/core-layers'
import { closeRing, createGeometryGeoJSON } from './place-geometry-geojson'

const place = (geometry: unknown) =>
  ({
    id: 'osm/way/1',
    name: { value: 'Park' },
    placeType: { value: 'Park' },
    geometry: { value: geometry },
  }) as unknown as Partial<Place>

const square = [
  { lat: 0, lng: 0 },
  { lat: 0, lng: 1 },
  { lat: 1, lng: 1 },
]

describe('closeRing', () => {
  test('repeats the first point when the ring is open', () => {
    expect(closeRing([[0, 0], [1, 0], [1, 1]])).toEqual([[0, 0], [1, 0], [1, 1], [0, 0]])
  })

  test('leaves a closed ring and a single point alone', () => {
    expect(closeRing([[0, 0], [1, 0], [0, 0]])).toHaveLength(3)
    expect(closeRing([[0, 0]])).toEqual([[0, 0]])
  })
})

describe('createGeometryGeoJSON', () => {
  test('returns the empty collection for a point or a missing geometry', () => {
    expect(createGeometryGeoJSON(place({ type: 'point' }))).toBe(EMPTY_PLACE_POLYGON_GEOJSON)
    expect(createGeometryGeoJSON({ id: 'x' })).toBe(EMPTY_PLACE_POLYGON_GEOJSON)
  })

  test('builds a line from nodes', () => {
    const out = createGeometryGeoJSON(place({ type: 'linestring', nodes: square }))
    expect(out.features[0].geometry).toEqual({
      type: 'LineString',
      coordinates: [[0, 0], [1, 0], [1, 1]],
    })
    expect(out.features[0].properties).toEqual({
      id: 'osm/way/1',
      name: 'Park',
      placeType: 'Park',
      geometryType: 'linestring',
    })
  })

  test('closes polygon rings, preferring rings over nodes', () => {
    const fromRings = createGeometryGeoJSON(place({ type: 'polygon', rings: [square], nodes: [] }))
    const fromNodes = createGeometryGeoJSON(place({ type: 'polygon', nodes: square }))
    const closed = [[[0, 0], [1, 0], [1, 1], [0, 0]]]
    expect(fromRings.features[0].geometry).toEqual({ type: 'Polygon', coordinates: closed })
    expect(fromNodes.features[0].geometry).toEqual({ type: 'Polygon', coordinates: closed })
  })

  test('reads multipolygons in both the ringed and the flat form', () => {
    const closed = [[0, 0], [1, 0], [1, 1], [0, 0]]
    const ringed = createGeometryGeoJSON(place({ type: 'multipolygon', polygons: [[square]] }))
    const flat = createGeometryGeoJSON(place({ type: 'multipolygon', polygons: [square] }))
    expect(ringed.features[0].geometry).toEqual({ type: 'MultiPolygon', coordinates: [[closed]] })
    expect(flat.features[0].geometry).toEqual({ type: 'MultiPolygon', coordinates: [[closed]] })
  })
})
