import { describe, expect, test } from 'bun:test'
import { TravelMode, type RoutingPreferences } from '../../../types/unified-routing.types'
import { buildGraphHopperCustomModel } from './graphhopper-custom-model'

const streetRule = (mode: TravelMode, prefs?: RoutingPreferences) =>
  buildGraphHopperCustomModel(mode, prefs)?.priority?.find((r) => r.if.includes('road_class == RESIDENTIAL'))

describe('walking on streets', () => {
  test('a street ranks below a separately mapped sidewalk, preferences or not', () => {
    for (const prefs of [undefined, { walkingSpeed: 4 }]) {
      const rule = streetRule(TravelMode.WALKING, prefs)
      expect(rule?.multiply_by).toBeLessThan(1)
      expect(rule?.multiply_by).toBeGreaterThanOrEqual(0.8)
    }
  })

  test('paths, shared streets and alleys keep their priority', () => {
    const rule = streetRule(TravelMode.WALKING)!
    for (const kept of ['FOOTWAY', 'PATH', 'PEDESTRIAN', 'LIVING_STREET', 'SERVICE', 'STEPS']) expect(rule.if).not.toContain(kept)
  })

  test('other modes are untouched', () => {
    expect(buildGraphHopperCustomModel(TravelMode.DRIVING, undefined)).toBeUndefined()
    expect(streetRule(TravelMode.CYCLING, { hills: 0.1 })).toBeUndefined()
  })
})
