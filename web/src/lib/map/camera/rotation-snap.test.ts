import { describe, expect, test } from 'vitest'
import { GridSnapMode } from '@/types/map.types'
import { rotationSnapBearing, rotationSnapTargets } from '@/lib/map/camera/rotation-snap'
import { GRIDDED_CITIES } from '@/lib/geo/gridded-cities'

const nowhere = { lng: -150, lat: -60 }

describe('rotationSnapBearing', () => {
  test('snaps a near-north bearing to north and leaves a far one alone', () => {
    const at = (bearing: number) =>
      rotationSnapBearing({ bearing, center: nowhere, northUpSnap: true, gridSnapMode: GridSnapMode.OFF })
    expect(at(5)).toBe(0)
    expect(at(-6.5)).toBe(0)
    expect(at(8)).toBeNull()
  })

  test('does not ease to a bearing the map already has', () => {
    expect(
      rotationSnapBearing({ bearing: 0.05, center: nowhere, northUpSnap: undefined, gridSnapMode: undefined }),
    ).toBeNull()
  })

  test('with every snap off there is nothing to snap to', () => {
    expect(
      rotationSnapBearing({ bearing: 1, center: nowhere, northUpSnap: false, gridSnapMode: GridSnapMode.OFF }),
    ).toBeNull()
  })

  test('over a gridded city the street grid is a target, and the nearer of grid and north wins', () => {
    const city = GRIDDED_CITIES.find(c => Math.abs(c.bearing) > 15 && Math.abs(c.bearing) < 40)!
    const center = city.center
    expect(
      rotationSnapBearing({ bearing: city.bearing + 2, center, northUpSnap: true, gridSnapMode: GridSnapMode.ALL }),
    ).toBeCloseTo(city.bearing, 6)
    expect(
      rotationSnapBearing({ bearing: 2, center, northUpSnap: true, gridSnapMode: GridSnapMode.ALL }),
    ).toBe(0)
    expect(
      rotationSnapBearing({ bearing: city.bearing + 2, center, northUpSnap: true, gridSnapMode: GridSnapMode.OFF }),
    ).toBeNull()
  })
})

describe('rotationSnapTargets', () => {
  const { center, bearing } = GRIDDED_CITIES.find(c => c.bearing > 15 && c.bearing < 40)!

  test('names north only while it is on, and the grid only over a city', () => {
    expect(rotationSnapTargets({ center: nowhere, northUpSnap: undefined, gridSnapMode: undefined })).toEqual([0])
    expect(rotationSnapTargets({ center, northUpSnap: true, gridSnapMode: GridSnapMode.NORTH_UP })).toEqual([0, bearing])
    expect(rotationSnapTargets({ center, northUpSnap: false, gridSnapMode: GridSnapMode.ALL })).toHaveLength(4)
    expect(rotationSnapTargets({ center, northUpSnap: false, gridSnapMode: GridSnapMode.OFF })).toEqual([])
  })
})
