import { describe, expect, it } from 'vitest'
import { countList, listOrder, placedCenter, resolveOrder } from './import-review'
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
