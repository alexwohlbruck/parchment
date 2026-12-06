import { describe, test, expect } from 'vitest'
import { toRecentPlaceEntry } from '@/lib/recents/recent-entries'
import type { Place } from '@/types/place.types'

const untitled = 'Ubicación'

function place(overrides: Record<string, unknown>): Partial<Place> {
  return { id: 'node/1', ...overrides } as Partial<Place>
}

describe('toRecentPlaceEntry', () => {
  test('titles by name, then coordinates, then the untitled label', () => {
    const center = { lat: 40.712345, lng: -74.006789 }
    expect(toRecentPlaceEntry(place({ name: { value: 'Café' } }), untitled)?.title).toBe('Café')
    expect(toRecentPlaceEntry(place({ geometry: { value: { center } } }), untitled)?.title).toBe(
      '40.7123, -74.0068',
    )
    expect(toRecentPlaceEntry(place({}), untitled)?.title).toBe(untitled)
  })

  test('skips places without an id', () => {
    expect(toRecentPlaceEntry({}, untitled)).toBeNull()
  })
})
