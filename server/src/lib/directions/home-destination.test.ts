import { describe, expect, test } from 'bun:test'
import { isSingleFamilyHome } from './home-destination'

const building = (tags: Record<string, string>, areaM2: number | null, detached = true) =>
  ({ id: 'way/1', tags, areaM2, distanceM: 0, detached })

describe('isSingleFamilyHome', () => {
  test('a detached house is home', () => {
    expect(isSingleFamilyHome(building({ building: 'house' }, 220))).toBe(true)
  })

  test('an untyped house-sized outline standing alone is home', () => {
    expect(isSingleFamilyHome(building({ building: 'yes' }, 187))).toBe(true)
  })

  test('a row house is not', () => {
    expect(isSingleFamilyHome(building({ building: 'house' }, 120, false))).toBe(false)
  })

  test('a big untyped building is not', () => {
    expect(isSingleFamilyHome(building({ building: 'yes' }, 2500))).toBe(false)
  })

  test('apartments, offices and businesses are not', () => {
    expect(isSingleFamilyHome(building({ building: 'apartments' }, 300))).toBe(false)
    expect(isSingleFamilyHome(building({ building: 'office' }, 300))).toBe(false)
    expect(isSingleFamilyHome(building({ building: 'yes', shop: 'bakery' }, 200))).toBe(false)
  })

  test('no building is not', () => {
    expect(isSingleFamilyHome(null)).toBe(false)
  })
})
