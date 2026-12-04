import { describe, expect, it } from 'vitest'
import { chartGeometry } from './chart-geometry'

describe('chartGeometry', () => {
  it('pairs each vertex with its elevation', () => {
    expect(chartGeometry([[1, 2], [3, 4]], [10, 20])).toEqual([
      { lng: 1, lat: 2, elevation: 10 },
      { lng: 3, lat: 4, elevation: 20 },
    ])
  })

  it('leaves elevation undefined where there is none', () => {
    expect(chartGeometry([[1, 2]])).toEqual([{ lng: 1, lat: 2, elevation: undefined }])
  })
})
