/**
 * Unit tests for the Geoapify category mapping.
 *
 * The OSM→Geoapify direction is derived by inverting the hand-written
 * Geoapify→OSM table at module load. That inversion is only lossless while
 * every preset id appears exactly once: a duplicate would silently make one of
 * the two categories unreachable from the preset side, so category search for
 * that preset would quietly return results for the wrong thing. The
 * uniqueness invariant is asserted directly rather than left implicit.
 */

import { describe, test, expect } from 'bun:test'
import {
  GEOAPIFY_TO_OSM_MAPPING,
  getGeoapifyCategory,
} from './geoapify-preset-mapping'

describe('table invariants', () => {
  test('every preset id maps from exactly one category', () => {
    // The reverse map is built by inversion; duplicates would drop entries.
    const presets = Object.values(GEOAPIFY_TO_OSM_MAPPING)

    expect(new Set(presets).size).toBe(presets.length)
  })

  test('categories use the dotted hierarchy or a bare top level', () => {
    for (const category of Object.keys(GEOAPIFY_TO_OSM_MAPPING)) {
      expect(category).toMatch(/^[a-z0-9_]+(\.[a-z0-9_]+)*$/)
    }
  })

  test('preset ids use the OSM key/value form or a bare key', () => {
    for (const preset of Object.values(GEOAPIFY_TO_OSM_MAPPING)) {
      expect(preset).toMatch(/^[a-z0-9_]+(\/[a-z0-9_:]+)*$/)
    }
  })

  test('the table is not empty', () => {
    expect(Object.keys(GEOAPIFY_TO_OSM_MAPPING).length).toBeGreaterThan(100)
  })
})

describe('getGeoapifyCategory', () => {
  test('resolves a known preset', () => {
    expect(getGeoapifyCategory('tourism/hotel')).toBe('accommodation.hotel')
  })

  test('returns null for an unmapped preset', () => {
    expect(getGeoapifyCategory('amenity/does_not_exist')).toBeNull()
  })

  test('returns null for an empty id', () => {
    expect(getGeoapifyCategory('')).toBeNull()
  })

  test('does not resolve inherited Object properties', () => {
    // A bare `[]`/`in` lookup would answer for prototype members, handing back
    // a function where the signature promises `string | null`. Reachable
    // whenever a preset id arrives from a request.
    expect(getGeoapifyCategory('constructor')).toBeNull()
    expect(getGeoapifyCategory('toString')).toBeNull()
    expect(getGeoapifyCategory('__proto__')).toBeNull()
  })
})
