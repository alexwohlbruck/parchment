/**
 * Unit tests for place deduplication and merging.
 *
 * This is the conflation layer that decides whether two results from different
 * providers are the same real-world place. Both failure modes are user-visible:
 * merging too eagerly collapses genuinely distinct neighbours into one pin,
 * while merging too little shows the same cafe three times.
 *
 * The rules encoded here and asserted below:
 *   - an intersection never merges with a non-intersection, even when
 *     co-located (a tram stop named "Hawthorne & 8th" sits right on the road
 *     intersection of the same name);
 *   - beyond 500m nothing merges, regardless of how well the names match;
 *   - the name-similarity bar RISES with distance — two "Starbucks" 400m apart
 *     need a much better match than two at the same coordinate;
 *   - when both places carry addresses and sit close together, a conflicting
 *     address blocks the merge outright.
 *
 * These are pure functions, so no mocking is involved.
 */

import { normalizeText } from '../lib/address-text'
import { describe, test, expect } from 'bun:test'
import {
  getSourcePriority,
  extractCommonsFilename,
  calculateTextSimilarity,
  extractNumbers,
  calculateAddressSimilarity,
  getAddressString,
  createTurfPoint,
  mergePlacesCollection,
  mergePlaces,
} from './merge.service'
import { SOURCE } from '../lib/constants'

/**
 * Place fixture. `mergePlaces` dereferences `externalIds`, `contactInfo` and
 * `ratings` without guarding, so those containers are always present here even
 * though the merge *decision* logic only reads name, geometry and address.
 */
function place(over: Partial<any> = {}): any {
  const { lat = 35.2, lng = -80.8, name = 'Cafe', ...rest } = over
  return {
    id: 'p1',
    name: { value: name, source: SOURCE.OSM },
    geometry: { value: { center: { lat, lng } }, source: SOURCE.OSM },
    sources: [{ id: SOURCE.OSM }],
    externalIds: {},
    contactInfo: {},
    ratings: {},
    tags: {},
    photos: [],
    reviews: [],
    ...rest,
  }
}

/** Build a structured address wrapper. */
function address(street1: string, over: Partial<any> = {}) {
  return { value: { street1, ...over }, source: SOURCE.OSM }
}

describe('getSourcePriority', () => {
  test('ranks OSM above Yelp', () => {
    expect(getSourcePriority(SOURCE.OSM)).toBeGreaterThan(
      getSourcePriority(SOURCE.YELP),
    )
  })

  test('returns 0 for an unknown source', () => {
    expect(getSourcePriority('made-up-source')).toBe(0)
  })
})

describe('extractCommonsFilename', () => {
  test('parses a direct upload URL', () => {
    expect(
      extractCommonsFilename(
        'https://upload.wikimedia.org/wikipedia/commons/e/ec/EastWest_Blvd.jpg',
      ),
    ).toBe('EastWest_Blvd.jpg')
  })

  test('parses a Special:FilePath URL', () => {
    expect(
      extractCommonsFilename(
        'https://commons.wikimedia.org/wiki/Special:FilePath/EastWest%20Blvd.jpg',
      ),
    ).toBe('EastWest_Blvd.jpg')
  })

  test('parses a File: page URL', () => {
    expect(
      extractCommonsFilename(
        'https://commons.wikimedia.org/wiki/File:EastWest_Blvd.jpg',
      ),
    ).toBe('EastWest_Blvd.jpg')
  })

  test('normalizes spaces to underscores so the forms compare equal', () => {
    const fromPath = extractCommonsFilename(
      'https://commons.wikimedia.org/wiki/Special:FilePath/EastWest%20Blvd.jpg',
    )
    const fromPage = extractCommonsFilename(
      'https://commons.wikimedia.org/wiki/File:EastWest_Blvd.jpg',
    )

    expect(fromPath).toBe(fromPage!)
  })

  test('returns null for a non-Commons URL', () => {
    expect(extractCommonsFilename('https://example.com/photo.jpg')).toBeNull()
  })

  test('returns null rather than throwing on junk input', () => {
    expect(extractCommonsFilename('not a url at all')).toBeNull()
  })
})

describe('normalizeText', () => {
  test('lowercases and trims', () => {
    expect(normalizeText('  Joe’s CAFE  ')).toBe('joe s cafe')
  })

  test('strips common business suffixes', () => {
    expect(normalizeText('Acme Inc')).toBe('acme')
    expect(normalizeText('Acme Corporation')).toBe('acme')
    expect(normalizeText('Acme LLC')).toBe('acme')
  })

  test('collapses punctuation into single spaces', () => {
    expect(normalizeText('Joe & Sons, Ltd.')).toBe('joe sons')
  })

  test('keeps accented letters intact', () => {
    // Global data — stripping diacritics would break non-English names.
    expect(normalizeText('Café Münster')).toBe('café münster')
  })

  test('handles an already-normal string unchanged', () => {
    expect(normalizeText('starbucks')).toBe('starbucks')
  })
})

describe('calculateTextSimilarity', () => {
  test('scores identical names as a perfect match', () => {
    expect(calculateTextSimilarity('Starbucks', 'Starbucks')).toBe(1)
  })

  test('ignores case', () => {
    expect(calculateTextSimilarity('STARBUCKS', 'starbucks')).toBe(1)
  })

  test('scores punctuation differences as a near match', () => {
    // The apostrophe normalizes to a space, splitting "Joe’s" into two tokens,
    // so this lands just under a perfect score rather than at 1.
    expect(
      calculateTextSimilarity('Joe’s Pizza', 'joes pizza'),
    ).toBeGreaterThan(0.8)
  })

  test('treats a business suffix as noise', () => {
    expect(calculateTextSimilarity('Acme Inc', 'Acme')).toBe(1)
  })

  test('scores unrelated names low', () => {
    expect(calculateTextSimilarity('Starbucks', 'Home Depot')).toBeLessThan(0.5)
  })

  test('returns 0 when either side is empty', () => {
    expect(calculateTextSimilarity('', 'Starbucks')).toBe(0)
    expect(calculateTextSimilarity('Starbucks', '')).toBe(0)
  })
})

describe('extractNumbers', () => {
  test('pulls house numbers out of a street string', () => {
    expect(extractNumbers('123 Main St')).toEqual(['123'])
  })

  test('keeps a letter suffix', () => {
    expect(extractNumbers('123a Main St')).toEqual(['123a'])
  })

  test('returns an empty list when there are none', () => {
    expect(extractNumbers('Main Street')).toEqual([])
  })
})

describe('calculateAddressSimilarity', () => {
  // The return type distinguishes "no information" from "the addresses
  // disagree": null means nothing to compare, 0 means a genuine conflict.
  test('returns null when either place has no address', () => {
    const withAddress = place({ address: address('123 Main St') })

    expect(calculateAddressSimilarity(place(), withAddress)).toBeNull()
    expect(calculateAddressSimilarity(withAddress, place())).toBeNull()
    expect(calculateAddressSimilarity(place(), place())).toBeNull()
  })

  test('matches identical structured addresses', () => {
    const a = place({ address: address('123 Main St') })
    const b = place({ address: address('123 Main St') })

    expect(calculateAddressSimilarity(a, b)).toBe(1)
  })

  test('resolves street-type abbreviations', () => {
    const a = place({ address: address('123 Main St') })
    const b = place({ address: address('123 Main Street') })

    expect(calculateAddressSimilarity(a, b)).toBe(1)
  })

  test('resolves directional abbreviations', () => {
    const a = place({ address: address('123 N Main St') })
    const b = place({ address: address('123 North Main Street') })

    expect(calculateAddressSimilarity(a, b)).toBe(1)
  })

  test('returns 0 — a positive conflict signal — when house numbers differ', () => {
    // Same street, different building: evidence they are NOT the same place,
    // which is why this is 0 rather than null.
    const a = place({ address: address('123 Main St') })
    const b = place({ address: address('456 Main St') })

    expect(calculateAddressSimilarity(a, b)).toBe(0)
  })

  test('falls back to the first segment of a formatted address', () => {
    const a = place({
      address: { value: { formatted: '123 Main St, Charlotte, NC' }, source: SOURCE.OSM },
    })
    const b = place({ address: address('123 Main St') })

    expect(calculateAddressSimilarity(a, b)).toBe(1)
  })

  test('returns null when no street can be extracted', () => {
    // A city-only address carries no comparable evidence either way.
    const a = place({ address: { value: { locality: 'Charlotte' }, source: SOURCE.OSM } })
    const b = place({ address: address('123 Main St') })

    expect(calculateAddressSimilarity(a, b)).toBeNull()
  })
})

describe('getAddressString', () => {
  test('prefers the formatted address', () => {
    expect(
      getAddressString(
        place({
          address: {
            value: { formatted: '123 Main St, Charlotte', street1: '123 Main St' },
            source: SOURCE.OSM,
          },
        }),
      ),
    ).toBe('123 Main St, Charlotte')
  })

  test('joins street and locality when unformatted', () => {
    expect(
      getAddressString(
        place({ address: address('123 Main St', { locality: 'Charlotte' }) }),
      ),
    ).toBe('123 Main St Charlotte')
  })

  test('returns null with no address at all', () => {
    expect(getAddressString(place())).toBeNull()
  })
})

describe('createTurfPoint', () => {
  test('emits GeoJSON lng/lat order', () => {
    const point = createTurfPoint(place({ lat: 35.2, lng: -80.8 }))

    expect(point.geometry.coordinates).toEqual([-80.8, 35.2])
  })
})

describe('mergePlacesCollection — merge decisions', () => {
  test('returns a single place untouched', () => {
    const only = [place()]

    expect(mergePlacesCollection(only)).toBe(only)
  })

  test('merges two identical co-located places', () => {
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks' }),
      place({ id: 'b', name: 'Starbucks', sources: [{ id: SOURCE.GOOGLE }] }),
    ])

    expect(merged).toHaveLength(1)
  })

  test('keeps clearly different places apart', () => {
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks' }),
      place({ id: 'b', name: 'Home Depot' }),
    ])

    expect(merged).toHaveLength(2)
  })

  test('never merges two geocoder rows, such as a street and an address on it', () => {
    const merged = mergePlacesCollection([
      place({ id: 'street', name: 'Elm Street', externalIds: { [SOURCE.PELIAS]: 'openstreetmap:street:polyline:1' } }),
      place({ id: 'address', name: '1100 Elm Street', externalIds: { [SOURCE.PELIAS]: 'openaddresses:address:us/nc/charlotte:1' } }),
    ])

    expect(merged).toHaveLength(2)
  })

  test('never merges two different OSM elements, such as an area and a restaurant named after it', () => {
    const merged = mergePlacesCollection([
      place({ id: 'area', name: 'Coney Island', externalIds: { [SOURCE.OSM]: 'way/506996041' } }),
      place({ id: 'restaurant', name: "Tom's Coney Island", externalIds: { [SOURCE.OSM]: 'way/248474804' } }),
    ])

    expect(merged).toHaveLength(2)
  })

  test('never merges an intersection with a non-intersection', () => {
    // A tram stop named after the crossing sits right on top of it.
    const merged = mergePlacesCollection([
      place({
        id: 'stop',
        name: 'Hawthorne & 8th',
        placeType: { value: 'TransitStop' },
      }),
      place({
        id: 'crossing',
        name: 'Hawthorne & 8th',
        placeType: { value: 'Intersection' },
      }),
    ])

    expect(merged).toHaveLength(2)
  })

  test('merges two intersections with the same name', () => {
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Hawthorne & 8th', placeType: { value: 'Intersection' } }),
      place({ id: 'b', name: 'Hawthorne & 8th', placeType: { value: 'Intersection' } }),
    ])

    expect(merged).toHaveLength(1)
  })

  test('never merges beyond the 500m cutoff', () => {
    // ~1.1km apart at this latitude.
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks', lat: 35.2, lng: -80.8 }),
      place({ id: 'b', name: 'Starbucks', lat: 35.21, lng: -80.8 }),
    ])

    expect(merged).toHaveLength(2)
  })

  test('the name bar rises with distance', () => {
    // "Cafe Bar" vs "Cafe Bistro" merges when co-located...
    const together = mergePlacesCollection([
      place({ id: 'a', name: 'Cafe Bar', lat: 35.2, lng: -80.8 }),
      place({ id: 'b', name: 'Cafe Bar Bistro', lat: 35.2, lng: -80.8 }),
    ])
    expect(together).toHaveLength(1)

    // ...but the same pair ~330m apart no longer clears the higher bar.
    const apart = mergePlacesCollection([
      place({ id: 'a', name: 'Cafe Bar', lat: 35.2, lng: -80.8 }),
      place({ id: 'b', name: 'Cafe Bar Bistro', lat: 35.203, lng: -80.8 }),
    ])
    expect(apart).toHaveLength(2)
  })

  test('a partially-matching address blocks a merge between close places', () => {
    // Similar-but-not-equal streets score between 0 and 0.7, which is what the
    // guard in shouldMergePlaces actually looks for.
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks', address: address('Main St') }),
      place({ id: 'b', name: 'Starbucks', address: address('Juniper Hollow Way') }),
    ])

    expect(merged).toHaveLength(2)
  })

  test('a directly conflicting house number blocks a merge', () => {
    // Two same-named branches ~22m apart at different street numbers — common
    // for chains with adjacent units. Before the null/0 split these collapsed
    // into a single pin, losing one from results.
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks', address: address('123 Main St') }),
      place({
        id: 'b',
        name: 'Starbucks',
        address: address('456 Main St'),
        lat: 35.2002,
      }),
    ])

    expect(merged).toHaveLength(2)
  })

  test('still merges when only one place has an address', () => {
    // Missing data must not be read as a conflict.
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks', address: address('123 Main St') }),
      place({ id: 'b', name: 'Starbucks', sources: [{ id: SOURCE.GOOGLE }] }),
    ])

    expect(merged).toHaveLength(1)
  })

  test('a matching address confirms a merge', () => {
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks', address: address('123 Main St') }),
      place({
        id: 'b',
        name: 'Starbucks',
        address: address('123 Main Street'),
        sources: [{ id: SOURCE.GOOGLE }],
      }),
    ])

    expect(merged).toHaveLength(1)
  })

  test('groups three duplicates into one', () => {
    const merged = mergePlacesCollection([
      place({ id: 'a', name: 'Starbucks' }),
      place({ id: 'b', name: 'Starbucks', sources: [{ id: SOURCE.GOOGLE }] }),
      place({ id: 'c', name: 'Starbucks', sources: [{ id: SOURCE.FOURSQUARE }] }),
    ])

    expect(merged).toHaveLength(1)
  })

  test('handles an empty input', () => {
    expect(mergePlacesCollection([])).toEqual([])
  })
})

describe('mergePlacesCollection — primary selection', () => {
  test('the highest-priority source wins the merged identity', () => {
    // Yelp (50) loses to OSM (100).
    const merged = mergePlacesCollection([
      place({ id: 'yelp', name: 'Starbucks', sources: [{ id: SOURCE.YELP }] }),
      place({ id: 'osm', name: 'Starbucks', sources: [{ id: SOURCE.OSM }] }),
    ])

    expect(merged).toHaveLength(1)
    expect(merged[0].id).toBe('osm')
  })

  test('the primary keeps its own ids and takes only missing ones from the rest', () => {
    const merged = mergePlacesCollection([
      place({ id: 'fsq', name: 'Starbucks', sources: [{ id: SOURCE.FOURSQUARE }], externalIds: { [SOURCE.FOURSQUARE]: 'f2', [SOURCE.YELP]: 'y1' } }),
      place({ id: 'osm', name: 'Starbucks', sources: [{ id: SOURCE.OSM }], externalIds: { [SOURCE.OSM]: 'node/1', [SOURCE.FOURSQUARE]: 'f1' } }),
    ])

    expect(merged[0].externalIds).toEqual({ [SOURCE.OSM]: 'node/1', [SOURCE.FOURSQUARE]: 'f1', [SOURCE.YELP]: 'y1' })
  })

  test('order in the input does not decide the winner', () => {
    const forward = mergePlacesCollection([
      place({ id: 'osm', name: 'Starbucks', sources: [{ id: SOURCE.OSM }] }),
      place({ id: 'yelp', name: 'Starbucks', sources: [{ id: SOURCE.YELP }] }),
    ])

    expect(forward[0].id).toBe('osm')
  })

  test('a place with an unknown source still merges', () => {
    const merged = mergePlacesCollection([
      place({ id: 'osm', name: 'Starbucks', sources: [{ id: SOURCE.OSM }] }),
      place({ id: 'weird', name: 'Starbucks', sources: [] }),
    ])

    expect(merged).toHaveLength(1)
    expect(merged[0].id).toBe('osm')
  })
})

describe('mergePlaces — permanent closure survives the merge', () => {
  /** Hours a third-party listing still serves for a business that has shut down. */
  const liveHours = (sourceId: string) => ({
    value: {
      regularHours: [{ day: 1, open: '09:00', close: '17:00' }],
      isOpen24_7: false,
      isPermanentlyClosed: false,
      isTemporarilyClosed: false,
      rawText: 'Mo-Fr 09:00-17:00',
    },
    sourceId,
    timestamp: '',
  })

  test('OSM lifecycle tags close a place whose hours came from elsewhere', () => {
    // PAR-287 exactly: the node carries `disused:amenity=cafe` and no OSM hours,
    // so every hour on the page arrives from a directory that never noticed.
    const [merged] = mergePlacesCollection([
      place({
        id: 'osm',
        name: "Larry's Ca Phe",
        tags: { 'disused:amenity': 'cafe', name: "Larry's Ca Phe" },
        sources: [{ id: SOURCE.OSM }],
      }),
      place({
        id: 'fsq',
        name: "Larry's Ca Phe",
        openingHours: liveHours(SOURCE.FOURSQUARE),
        sources: [{ id: SOURCE.FOURSQUARE }],
      }),
    ])

    expect(merged.openingHours!.value.isPermanentlyClosed).toBe(true)
    expect(merged.openingHours!.value.regularHours).toEqual([])
  })

  test('a single unmerged place is closed by its own tags', () => {
    // mergePlaces short-circuits when there is nothing to merge against.
    const [merged] = mergePlacesCollection([
      place({
        id: 'osm',
        tags: { 'disused:amenity': 'cafe' },
        openingHours: liveHours(SOURCE.OSM),
      }),
    ])

    expect(merged.openingHours!.value.isPermanentlyClosed).toBe(true)
  })

  test('a live place keeps its merged hours', () => {
    const [merged] = mergePlacesCollection([
      place({ id: 'osm', name: 'Cafe', tags: { amenity: 'cafe' }, sources: [{ id: SOURCE.OSM }] }),
      place({
        id: 'fsq',
        name: 'Cafe',
        openingHours: liveHours(SOURCE.FOURSQUARE),
        sources: [{ id: SOURCE.FOURSQUARE }],
      }),
    ])

    expect(merged.openingHours!.value.isPermanentlyClosed).toBe(false)
    expect(merged.openingHours!.value.regularHours).toHaveLength(1)
  })
})

describe('mergePlaces — photos', () => {
  const photo = (url: string, sourceId: string) => ({ value: { url, sourceId }, sourceId })

  test('curated photos lead and supply the primary; review photos keep their order after', () => {
    const merged = mergePlaces(
      place({ photos: [photo('https://r/1', SOURCE.MANGROVE), photo('https://r/2', SOURCE.MANGROVE)] }),
      place({ photos: [photo('https://commons/1', SOURCE.WIKIPEDIA)] }),
    )
    expect(merged.photos.map((p: any) => p.value.url)).toEqual(['https://commons/1', 'https://r/1', 'https://r/2'])
    expect(merged.photos.map((p: any) => p.value.isPrimary)).toEqual([true, false, false])
  })
})
