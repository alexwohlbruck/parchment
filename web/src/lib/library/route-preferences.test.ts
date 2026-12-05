import { describe, expect, test } from 'vitest'
import { preferencesFor, routingPreferencesFor } from './route-preferences'

describe('routingPreferencesFor', () => {
  const all = { avoidHills: true, preferPaved: true, bicycleType: 'Road' as const }

  test('cycling maps every preference', () => {
    expect(routingPreferencesFor('cycling', all)).toEqual({ hills: 0, surfaceQuality: 1, bicycleType: 'Road' })
  })

  test('walking only avoids hills', () => {
    expect(routingPreferencesFor('walking', all)).toEqual({ hills: 0 })
  })

  test('driving and unset preferences send nothing', () => {
    expect(routingPreferencesFor('driving', all)).toEqual({})
    expect(routingPreferencesFor('cycling', undefined)).toEqual({})
  })
})

describe('preferencesFor', () => {
  test('drops what the mode ignores and anything unset', () => {
    expect(preferencesFor('walking', { avoidHills: true, bicycleType: 'Mountain' })).toEqual({ avoidHills: true })
    expect(preferencesFor('cycling', { avoidHills: false })).toBeUndefined()
    expect(preferencesFor('driving', { avoidHills: true })).toBeUndefined()
  })
})
