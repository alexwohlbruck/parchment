import { describe, expect, it } from 'vitest'
import { askAnswerTarget, noteTarget, reviewTarget, userTarget } from './report-target'
import type { OsmNote } from '@/types/notes.types'

describe('report targets', () => {
  it('a review carries its author key and what the reporter saw', () => {
    const review = {
      sourceId: 'mangrove',
      value: { id: 'rev-1', text: 'Great', authorName: 'Sam', url: 'https://mangrove.reviews/r/1' },
    } as const
    expect(reviewTarget(review as never, { id: 'osm/node/1', name: { value: 'Cafe', sourceId: 'osm' } as never })).toEqual({
      contentType: 'review',
      contentId: 'mangrove:rev-1',
      authorKey: 'mangrove:Sam',
      authorName: 'Sam',
      context: {
        text: 'Great',
        authorName: 'Sam',
        placeId: 'osm/node/1',
        placeName: 'Cafe',
        url: 'https://mangrove.reviews/r/1',
      },
    })
  })

  it('an anonymous review can be reported but has no one to block', () => {
    const target = reviewTarget({ sourceId: 'foursquare', value: { id: 'tip', text: 'ok' } } as never, {})
    expect(target.authorKey).toBeUndefined()
  })

  it("a note is its opener's", () => {
    const note: OsmNote = {
      id: 42,
      lat: 0,
      lng: 0,
      status: 'open',
      createdAt: '',
      comments: [{ uid: 7, user: 'mapper', action: 'opened', text: 'Pothole', date: '' }],
    }
    expect(noteTarget(note)).toMatchObject({ contentId: '42', authorKey: 'osm:7', authorName: 'mapper' })
  })

  it('an Ask answer includes the question and has no author', () => {
    const target = askAnswerTarget('ask-1', 'Try the park', 'Where to walk?')
    expect(target.authorKey).toBeUndefined()
    expect(target.context.text).toBe('Q: Where to walk?\n\nA: Try the park')
  })

  it('a user is keyed by lowercase handle', () => {
    expect(userTarget('Sam@Peer.test').authorKey).toBe('parchment:sam@peer.test')
  })
})
