import { describe, expect, test } from 'bun:test'
import { overpassString, overpassTagFilter } from './overpass-ql'

describe('overpassString', () => {
  test('quotes a plain value', () => {
    expect(overpassString('cafe')).toBe('"cafe"')
  })

  test('escapes quotes and backslashes so a value cannot close the literal', () => {
    expect(overpassString('a"];out;')).toBe('"a\\"];out;"')
    expect(overpassString('a\\"')).toBe('"a\\\\\\""')
  })

  test('escapes newlines and tabs, and drops other control characters', () => {
    expect(overpassString('a\nb\tc\u0000d')).toBe('"a\\nb\\tcd"')
  })
})

describe('overpassTagFilter', () => {
  test('builds one bracket per tag', () => {
    expect(overpassTagFilter({ amenity: 'cafe', cuisine: 'coffee_shop' })).toBe(
      '["amenity"="cafe"]["cuisine"="coffee_shop"]',
    )
  })

  test('escapes keys as well as values', () => {
    expect(overpassTagFilter({ 'x"]': 'y' })).toBe('["x\\"]"="y"]')
  })
})
