import { describe, expect, test } from 'bun:test'
import { isDirectionWord, riderHeadsign } from './headsign'

describe('isDirectionWord', () => {
  test.each(['Inbound', 'outbound', 'Northbound', ' West ', 'Clockwise', 'Counterclockwise'])('%s', (h) => {
    expect(isDirectionWord(h)).toBe(true)
  })

  test.each(['Inwood', 'South End', 'Westfield', 'Uptown & The Bronx'])('%s is a place', (h) => {
    expect(isDirectionWord(h)).toBe(false)
  })
})

describe('riderHeadsign', () => {
  test('keeps a real headsign', () => {
    expect(riderHeadsign('South to I-485/S. Blvd', 'I-485')).toBe('South to I-485/S. Blvd')
  })

  test('swaps a direction word for the last stop', () => {
    expect(riderHeadsign('Inbound', 'Charlotte Transportation Center', 'North Davidson')).toBe(
      'Charlotte Transportation Center',
    )
  })

  test('falls back to the route name', () => {
    expect(riderHeadsign('Inbound', undefined, 'North Davidson')).toBe('North Davidson')
  })

  test('keeps the direction word when nothing better is known', () => {
    expect(riderHeadsign('Outbound', undefined, 'Outbound')).toBe('Outbound')
  })
})
