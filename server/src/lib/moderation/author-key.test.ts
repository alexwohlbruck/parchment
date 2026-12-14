import { describe, expect, test } from 'bun:test'
import {
  noteAuthorKey,
  parchmentAuthorKey,
  reviewAuthorKey,
  withoutBlockedNotes,
  withoutBlockedReviews,
} from './author-key'
import type { OsmNote } from '../../types/osm-note.types'

const review = (sourceId: string, authorName?: string, id = 'r1') =>
  ({ sourceId, value: { id, text: 'Nice', authorName } }) as any

const note = (id: number, uids: (number | undefined)[]): OsmNote => ({
  id,
  lat: 0,
  lng: 0,
  status: 'open',
  createdAt: '',
  comments: uids.map((uid, i) => ({
    uid,
    date: '',
    action: i === 0 ? 'opened' : 'commented',
    text: `c${i}`,
  })),
})

describe('author keys', () => {
  test('are namespaced by where the content came from', () => {
    expect(parchmentAuthorKey('Alex@Parchment.app')).toBe('parchment:alex@parchment.app')
    expect(reviewAuthorKey(review('mangrove', ' Sam '))).toBe('mangrove:Sam')
    expect(reviewAuthorKey(review('mangrove'))).toBeNull()
    expect(noteAuthorKey(note(1, [42]))).toBe('osm:42')
    expect(noteAuthorKey(note(1, [undefined]))).toBeNull()
  })
})

describe('withoutBlockedReviews', () => {
  const place = {
    id: 'p',
    reviews: [review('mangrove', 'Sam', 'a'), review('mangrove', 'Kim', 'b'), review('foursquare', undefined, 'c')],
  }

  test('removes reviews by blocked authors and keeps anonymous ones', () => {
    const result = withoutBlockedReviews(place, new Set(['mangrove:Sam']))
    expect(result.reviews!.map((r) => r.value.id)).toEqual(['b', 'c'])
  })

  test('removes reviews the user reported', () => {
    const result = withoutBlockedReviews(place, new Set(), new Set(['review:mangrove:b']))
    expect(result.reviews!.map((r) => r.value.id)).toEqual(['a', 'c'])
  })

  test('returns the same object when nothing is blocked', () => {
    expect(withoutBlockedReviews(place, new Set())).toBe(place)
    expect(withoutBlockedReviews(place, new Set(['osm:1']))).toBe(place)
  })
})

describe('withoutBlockedNotes', () => {
  test('drops notes the user reported', () => {
    const result = withoutBlockedNotes([note(1, [7]), note(2, [8])], new Set(), new Set(['note:1']))
    expect(result.map((n) => n.id)).toEqual([2])
  })


  test('drops notes a blocked user opened and their comments elsewhere', () => {
    const notes = [note(1, [7, 8]), note(2, [8, 7, 9])]
    const result = withoutBlockedNotes(notes, new Set(['osm:7']))
    expect(result.map((n) => n.id)).toEqual([2])
    expect(result[0].comments.map((c) => c.uid)).toEqual([8, 9])
  })
})
