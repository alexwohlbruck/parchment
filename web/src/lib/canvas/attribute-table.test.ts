import { describe, it, expect } from 'vitest'
import type { Feature } from 'geojson'
import { attributeColumns, attributeRows, featureAnchor } from './attribute-table'

const point = (properties: Record<string, unknown>, coordinates = [0, 0]): Feature => ({
  type: 'Feature',
  geometry: { type: 'Point', coordinates },
  properties,
})

const features = [
  point({ name: 'Central Park', acres: 843, OBJECTID: 1 }),
  point({ name: 'Prospect Park', borough: 'Brooklyn' }),
]

describe('attributeColumns', () => {
  it('unions every feature\'s keys in first-seen order, without bookkeeping', () => {
    expect(attributeColumns(features).map(column => column.key)).toEqual([
      'name',
      'acres',
      'borough',
    ])
  })
})

describe('attributeRows', () => {
  const columns = attributeColumns(features)

  it('keeps one row per feature, blank where a feature lacks a column', () => {
    const rows = attributeRows(features, columns)
    expect(rows).toHaveLength(2)
    expect(rows[1].cells[1]).toBeNull()
  })

  it('searches every value, ignoring case', () => {
    expect(attributeRows(features, columns, 'brook').map(row => row.index)).toEqual([1])
    expect(attributeRows(features, columns, '843').map(row => row.index)).toEqual([0])
    expect(attributeRows(features, columns, 'nowhere')).toEqual([])
  })
})

describe('featureAnchor', () => {
  it('anchors a point on itself and a shape inside itself', () => {
    expect(featureAnchor(point({}, [3, 4]))?.center).toEqual([3, 4])
    const square: Feature = {
      type: 'Feature',
      properties: {},
      geometry: { type: 'Polygon', coordinates: [[[0, 0], [2, 0], [2, 2], [0, 2], [0, 0]]] },
    }
    const anchor = featureAnchor(square)!
    expect(anchor.bounds).toEqual([0, 0, 2, 2])
    expect(anchor.center[0]).toBeGreaterThanOrEqual(0)
    expect(anchor.center[0]).toBeLessThanOrEqual(2)
  })
})
