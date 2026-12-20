import { describe, expect, test } from 'bun:test'
import { isHomeDestination } from './home-destination'

const county = { tags: { boundary: 'administrative' } }
const neighbourhood = { tags: { place: 'neighbourhood' } }

describe('isHomeDestination', () => {
  test('a subdivision is home', () => {
    expect(isHomeDestination([{ tags: { landuse: 'residential' } }, county])).toBe(true)
  })

  test('a detached house is home', () => {
    expect(isHomeDestination([{ tags: { building: 'house' } }, county])).toBe(true)
  })

  test('the innermost area decides', () => {
    expect(isHomeDestination([
      { tags: { building: 'apartments' } },
      { tags: { landuse: 'residential' } },
    ])).toBe(false)
  })

  test('districts are looked through', () => {
    expect(isHomeDestination([neighbourhood, { tags: { landuse: 'residential' } }])).toBe(true)
  })

  test('a downtown address or an office is not home', () => {
    expect(isHomeDestination([neighbourhood, county])).toBe(false)
    expect(isHomeDestination([{ tags: { building: 'office' } }, county])).toBe(false)
    expect(isHomeDestination([])).toBe(false)
  })
})
