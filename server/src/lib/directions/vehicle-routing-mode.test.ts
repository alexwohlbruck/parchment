import { describe, test, expect } from 'bun:test'
import { isRiddenVehicle } from './vehicle-routing-mode'

describe('isRiddenVehicle', () => {
  test('bikes, e-bikes and scooters are ridden', () => {
    for (const type of ['bike', 'e-bike', 'scooter', 'e-scooter']) {
      expect(isRiddenVehicle({ type })).toBe(true)
    }
  })

  test('cars, trucks, mopeds and unknown types are not', () => {
    for (const type of ['car', 'truck', 'moped', 'hoverboard']) {
      expect(isRiddenVehicle({ type })).toBe(false)
    }
  })
})
