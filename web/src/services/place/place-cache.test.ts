import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import type { Place } from '@/types/place.types'
import { buildPlaceCacheKey, createPlaceCache } from './place-cache'

const place = (id: string) => ({ id }) as Place
let current = createPlaceCache()
const cache = () => current

beforeEach(() => {
  current = createPlaceCache()
  vi.useFakeTimers()
})
afterEach(() => vi.useRealTimers())

describe('place cache', () => {
  test('serves a place by its request key or by its id', () => {
    cache().set('id=1', place('osm/node/1'))
    expect(cache().get('id=1')?.data.id).toBe('osm/node/1')
    expect(cache().get('lat=1&lng=2', 'osm/node/1')?.data.id).toBe('osm/node/1')
    expect(cache().get('lat=1&lng=2')).toBeNull()
  })

  test('goes stale after 10 minutes', () => {
    cache().set('id=1', place('a'))
    const entry = cache().get('id=1')!
    expect(cache().isStale(entry)).toBe(false)
    vi.advanceTimersByTime(10 * 60 * 1000 + 1)
    expect(cache().isStale(entry)).toBe(true)
  })

  test('drops the least recently set entry past 50, with its id index', () => {
    for (let i = 0; i < 50; i++) cache().set(`k${i}`, place(`p${i}`))
    cache().set('k0', place('p0'))
    cache().set('k50', place('p50'))
    expect(cache().get('k1')).toBeNull()
    expect(cache().get('other', 'p1')).toBeNull()
    expect(cache().get('k0')?.data.id).toBe('p0')
    expect(cache().get('k50')?.data.id).toBe('p50')
  })
})

describe('buildPlaceCacheKey', () => {
  test('ignores parameter order', () => {
    expect(buildPlaceCacheKey({ b: '2', a: '1' })).toBe('a=1&b=2')
  })
})
