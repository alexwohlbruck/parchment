import { describe, expect, it } from 'vitest'
import { countList, listOrder, placedCenter, resolveOrder, searchAnchors } from './import-review'
import type { ImportList, ResolvedCandidate } from './import.types'

const list: ImportList = {
  key: 'l',
  name: 'Trip',
  kind: 'list',
  entries: [
    { key: 'a', name: 'A', googleCid: '1' },
    { key: 'b', name: 'B', lat: 10, lng: 20 },
    { key: 'c', name: 'C', lat: 12, lng: 22 },
    { key: 'd', name: 'D' },
  ],
}

function resolved(key: string, status: ResolvedCandidate['status'], lat = 0, lng = 0): ResolvedCandidate {
  return {
    key,
    status,
    place: status === 'missing' ? null : { externalIds: { osm: key }, name: key, address: null, lat, lng },
  }
}

describe('countList', () => {
  it('counts found, guessed and missing, treating unresolved entries as missing', () => {
    const byKey = { a: resolved('a', 'guessed'), b: resolved('b', 'matched'), c: resolved('c', 'located') }
    expect(countList(list, byKey)).toEqual({ total: 4, found: 2, guessed: 1, missing: 1 })
  })
})

describe('placedCenter', () => {
  it('averages placed entries and ignores guesses, which may be in the wrong city', () => {
    const byKey = { a: resolved('a', 'guessed', 50, 50), b: resolved('b', 'matched', 10, 20), c: resolved('c', 'located', 12, 22) }
    expect(placedCenter(list.entries, byKey)).toEqual({ lat: 11, lng: 21 })
  })

  it('has no center before anything is placed', () => {
    expect(placedCenter(list.entries, {})).toBeUndefined()
  })
})

describe('resolveOrder', () => {
  it('puts entries with coordinates first', () => {
    expect(resolveOrder(list).map(entry => entry.key)).toEqual(['b', 'c', 'a', 'd'])
  })
})

describe('listOrder', () => {
  it('puts the lists with the most coordinates first', () => {
    const bare: ImportList = { key: 'bare', name: 'Bare', kind: 'list', entries: [{ key: 'x', name: 'X' }] }
    expect(listOrder([bare, list]).map(l => l.key)).toEqual(['l', 'bare'])
  })
})

describe('searchAnchors', () => {
  const nyc = { lat: 40.73, lng: -73.99 }
  const entries = ['n1', 'n2', 'c1', 'g'].map(key => ({ key, name: key }))
  const byKey = {
    n1: resolved('n1', 'matched', 40.72, -73.99),
    n2: resolved('n2', 'located', 40.78, -73.96),
    c1: resolved('c1', 'matched', 41.88, -87.63),
    g: resolved('g', 'guessed', 34.05, -118.24),
  }

  it('gives each city its own anchor, biggest first, ignoring guesses', () => {
    const anchors = searchAnchors(entries, byKey, nyc)
    expect(anchors).toHaveLength(2)
    expect(anchors[0].lat).toBeCloseTo(40.75)
    expect(anchors[1]).toEqual({ lat: 41.88, lng: -87.63 })
  })

  it('adds the fallback when it is far from every anchor', () => {
    const anchors = searchAnchors(entries, byKey, { lat: 51.5, lng: -0.12 })
    expect(anchors.at(-1)).toEqual({ lat: 51.5, lng: -0.12 })
  })
})
