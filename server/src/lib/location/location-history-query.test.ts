import { describe, expect, test } from 'bun:test'
import {
  parseHistoryRange,
  parsePlaceVisitQuery,
  parseStatsRange,
} from './location-history-query'

describe('parseHistoryRange', () => {
  test('parses an ascending window', () => {
    expect(parseHistoryRange('2026-01-01T00:00:00Z', '2026-01-02T00:00:00Z')).toEqual({
      start: new Date('2026-01-01T00:00:00Z'),
      end: new Date('2026-01-02T00:00:00Z'),
    })
  })

  test('says which rule a bad window breaks', () => {
    expect(parseHistoryRange('soon', '2026-01-02')).toBe('unparseable')
    expect(parseHistoryRange('2026-01-02', '2026-01-01')).toBe('not-ascending')
    expect(parseHistoryRange('2026-01-01', '2026-01-01')).toBe('not-ascending')
  })
})

describe('parseStatsRange', () => {
  test('needs both ends and a valid ascending window', () => {
    expect(parseStatsRange('2026-01-01', '2026-01-08')).toEqual({
      start: new Date('2026-01-01'),
      end: new Date('2026-01-08'),
    })
    expect(parseStatsRange('2026-01-01', undefined)).toBeUndefined()
    expect(parseStatsRange('nope', '2026-01-08')).toBeUndefined()
    expect(parseStatsRange('2026-01-08', '2026-01-01')).toBeUndefined()
  })
})

describe('parsePlaceVisitQuery', () => {
  test('is null without a numeric coordinate', () => {
    expect(parsePlaceVisitQuery({ lat: 'x', lng: '2' })).toBeNull()
  })

  test('keeps only the extras that are well formed', () => {
    expect(
      parsePlaceVisitQuery({
        lat: '40.7',
        lng: '-74',
        minLat: '40',
        minLng: '-75',
        maxLat: '41',
        maxLng: '-73',
        radius: '150',
        recentLimit: '5',
      }),
    ).toEqual({
      lat: 40.7,
      lng: -74,
      bounds: { minLat: 40, minLng: -75, maxLat: 41, maxLng: -73 },
      radius: 150,
      recentLimit: 5,
    })
    expect(
      parsePlaceVisitQuery({ lat: '1', lng: '2', minLat: '40', radius: 'wide' }),
    ).toEqual({ lat: 1, lng: 2 })
    expect(
      parsePlaceVisitQuery({ lat: '1', lng: '2', minLat: '41', minLng: '0', maxLat: '40', maxLng: '1' }),
    ).toEqual({ lat: 1, lng: 2 })
  })
})
