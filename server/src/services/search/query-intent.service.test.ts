import { describe, expect, test } from 'bun:test'
import { classifyQuery } from './query-intent.service'

const classify = (query: string, resultTitles?: string[]) =>
  classifyQuery(query, { language: 'en-US', resultTitles })

describe('classifyQuery', () => {
  test.each([
    'starbucks',
    'coffee',
    'central park',
    '123 main st',
    'thai food',
    'cafes near me',
    '',
  ])('looks up %p', (query) => {
    expect(classify(query).intent).toBe('lookup')
  })

  test.each([
    'quiet cafe with outdoor seating',
    'where can I get pho after 10',
    'bars open late',
    'pizza within a 10 min walk',
    'somewhere good for a date',
    'pizza or tacos',
    'coffee?',
    'starbucks open now',
    'bubble tea shop in brooklyn heights',
  ])('asks %p', (query) => {
    expect(classify(query).intent).toBe('ask')
  })

  test.each<{ query: string; category: string; tags?: Record<string, string>; openNow?: boolean }>([
    { query: 'cafes with outdoor seating open now', category: 'amenity/cafe', tags: { outdoor_seating: 'yes' }, openNow: true },
    { query: 'open cafes', category: 'amenity/cafe', openNow: true },
    { query: 'grocery stores nearby open now', category: 'shop/supermarket', openNow: true },
    { query: 'coffee shops with wifi', category: 'group/coffee_shop', tags: { internet_access: 'wlan', 'internet_access:fee': 'no' } },
    { query: 'restaurants with takeout', category: 'amenity/restaurant', tags: { takeaway: 'yes' } },
    { query: 'fast food drive through', category: 'amenity/fast_food', tags: { drive_through: 'yes' } },
    { query: 'outdoor seating open now', category: 'outdoor_seating/yes', openNow: true },
    { query: 'pharmacies with a drive through', category: 'group/pharmacies', tags: { drive_through: 'yes' } },
  ])('browses $query', ({ query, category, tags, openNow }) => {
    const intent = classify(query)
    expect(intent).toMatchObject({ intent: 'browse', category: { id: category }, residual: '' })
    expect({ tags: intent.tags, openNow: intent.openNow }).toEqual({ tags, openNow })
  })

  test.each([
    ['cafes open until 10pm', '22:00'],
    ['cafes open till 10', '22:00'],
    ['coffee shops with wifi open until 9:30 pm', '21:30'],
    ['bars open past 2', '02:00'],
    ['bars open til midnight', '00:00'],
    ['restaurants open until 23:00', '23:00'],
    ['cafes that are open until at least 8 p.m.', '20:00'],
  ])('browses %p for places open until %s', (query, openUntil) => {
    expect(classify(query)).toMatchObject({ intent: 'browse', openUntil, residual: '' })
  })

  test.each([
    ['bakeries open at 6am', '06:00'],
    ['cafes that open at 7:30 am', '07:30'],
    ['restaurants open at noon', '12:00'],
    ['gyms open by 05:00', '05:00'],
  ])('browses %p for places open at %s', (query, openAt) => {
    expect(classify(query)).toMatchObject({ intent: 'browse', openAt, residual: '' })
  })

  test('asks when an opening hour could be morning or evening', () => {
    expect(classify('restaurants open at 7').intent).toBe('ask')
  })

  test('asks when the closing time is not a time', () => {
    expect(classify('cafes open until late').intent).toBe('ask')
    expect(classify('cafes open until 25').intent).toBe('ask')
  })

  test('names the attributes it filters on', () => {
    expect(classify('bars with outdoor seating').attributes).toEqual([
      { id: 'outdoor_seating/yes', name: 'Outdoor Seating' },
    ])
  })

  test('asks when category results cannot be filtered on the attribute', () => {
    expect(classify('dog friendly cafes')).toMatchObject({ intent: 'ask', residual: 'cafes' })
  })

  test('keeps a bare category as a lookup', () => {
    expect(classify('restaurants nearby')).toMatchObject({
      intent: 'lookup',
      category: { id: 'amenity/restaurant' },
    })
  })

  test('treats a query naming a result exactly as a lookup unless it ends in a question mark', () => {
    expect(classify('Cafe Open Now', ['Cafe Open Now']).intent).toBe('lookup')
    expect(classify('Is The Coffee Shop open?', ['Is The Coffee Shop open']).intent).toBe('ask')
  })
})
