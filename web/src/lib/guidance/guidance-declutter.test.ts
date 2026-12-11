import { describe, expect, test } from 'vitest'
import { guidanceHiddenLayers, mutedWhileGuiding } from './guidance-declutter'

describe('guidanceHiddenLayers', () => {
  test('hides points of interest, stations and pins, and keeps road and place names', () => {
    expect(guidanceHiddenLayers([
      { id: 'poi-level-1', type: 'symbol', sourceLayer: 'poi' },
      { id: 'transit-stops', type: 'symbol', sourceLayer: 'poi' },
      { id: 'bike-share', type: 'symbol' },
      { id: 'saved-places', type: 'symbol' },
      { id: 'road-label', type: 'symbol', sourceLayer: 'transportation_name' },
      { id: 'city-label', type: 'symbol', sourceLayer: 'place' },
      { id: 'water-label', type: 'symbol', sourceLayer: 'water_name' },
      { id: 'guidance-hazards', type: 'symbol' },
      { id: 'road', type: 'line', sourceLayer: 'transportation' },
    ])).toEqual(['poi-level-1', 'transit-stops', 'bike-share', 'saved-places'])
  })

  test('brings the entrance and door signs back for a station step only', () => {
    expect(['Fixture dots', 'Fixtures', 'Indoor fixtures'].map(id => mutedWhileGuiding(id, false))).toEqual([true, true, true])
    expect(['Fixture dots', 'Fixtures', 'Indoor fixtures'].map(id => mutedWhileGuiding(id, true))).toEqual([false, false, false])
    expect(mutedWhileGuiding('poi-level-1', true)).toBe(true)
  })
})
