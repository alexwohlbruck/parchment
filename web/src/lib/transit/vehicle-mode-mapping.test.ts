import { describe, expect, it } from 'vitest'
import { vehicleDisplayName } from './vehicle-mode-mapping'

describe('vehicleDisplayName', () => {
  it('prefers the name the rider gave it', () => {
    expect(vehicleDisplayName({ name: 'Blue Civic', type: 'car' })).toBe('Blue Civic')
  })

  it('falls back to the type label', () => {
    expect(vehicleDisplayName({ name: null, type: 'e-bike' })).toBe('E-bike')
  })
})
