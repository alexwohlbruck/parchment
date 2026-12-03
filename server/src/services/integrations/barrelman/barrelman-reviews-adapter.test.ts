import { describe, test, expect } from 'bun:test'
import { adaptMangroveReviews, type BarrelmanReviews } from './barrelman-reviews-adapter'
import { SOURCE } from '../../../constants/sources'

const SUBJECT = { name: "Amelie's", lat: 35.2271, lng: -80.8431 }

type Item = BarrelmanReviews['items'][number]
const item = (over: Partial<Item> = {}): Item => ({
  id: 'sig-1',
  source: 'mangrove',
  rating: 80,
  text: 'Great coffee',
  author: 'ana',
  language: 'en',
  license: 'CC-BY-4.0',
  images: [],
  createdAt: '2026-11-01T12:00:00.000Z',
  updatedAt: '2026-11-01T12:00:00.000Z',
  ...over,
})
const block = (items: Item[], over: Partial<BarrelmanReviews> = {}): BarrelmanReviews => ({
  rating: 80,
  count: items.length,
  ratedCount: items.filter((i) => i.rating != null).length,
  items,
  ...over,
})

describe('adaptMangroveReviews', () => {
  test('returns null for a place without reviews', () => {
    expect(adaptMangroveReviews(null, SUBJECT)).toBeNull()
    expect(adaptMangroveReviews(block([]), SUBJECT)).toBeNull()
  })

  test('maps written reviews to the 0–1 scale, credited to Mangrove', () => {
    const result = adaptMangroveReviews(block([item(), item({ id: 'sig-2', text: null })]), SUBJECT)!
    expect(result.reviews.map((r) => r.value)).toEqual([
      {
        id: 'sig-1',
        text: 'Great coffee',
        rating: 0.8,
        authorName: 'ana',
        createdAt: '2026-11-01T12:00:00.000Z',
        language: 'en',
      },
    ])
    expect(result.reviews[0].sourceId).toBe(SOURCE.MANGROVE)
  })

  test('counts only rated reviews toward the rating', () => {
    const result = adaptMangroveReviews(
      block([item({ rating: 60 }), item({ id: 'sig-2', rating: null })], { rating: 60 }),
      SUBJECT,
    )!
    expect(result.ratings?.rating.value).toBe(0.6)
    expect(result.ratings?.reviewCount.value).toBe(1)
  })

  test("turns review images into place photos carrying the author and licence", () => {
    const result = adaptMangroveReviews(
      block([item({ images: [{ src: 'https://files.mangrove.reviews/a', label: 'Patio' }] })]),
      SUBJECT,
    )!
    expect(result.photos.map((p) => p.value)).toEqual([
      {
        url: 'https://files.mangrove.reviews/a',
        sourceId: SOURCE.MANGROVE,
        alt: 'Patio',
        metadata: { license: 'CC-BY-4.0', author: 'ana' },
      },
    ])
  })

  test('links the source to the place on mangrove.reviews', () => {
    const { source } = adaptMangroveReviews(block([item()]), SUBJECT)!
    expect(source.id).toBe(SOURCE.MANGROVE)
    expect(source.url).toStartWith('https://mangrove.reviews/search?sub=geo%3A35.2271%2C-80.8431')
  })
})
