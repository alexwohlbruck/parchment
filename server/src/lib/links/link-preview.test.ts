import { describe, expect, test } from 'bun:test'

import { cardMeta, formatDistance, formatDuration, previewTarget } from './link-preview'

describe('previewTarget', () => {
  test.each([
    ['/place/node/123', { kind: 'place', osmId: 'node/123' }],
    ['/place/location/Romare%20Bearden%20Park/35.2246/-80.8459', { kind: 'point', name: 'Romare Bearden Park', lat: 35.2246, lng: -80.8459 }],
    ['/place/coords/35.2/-80.8?tab=photos', { kind: 'point', lat: 35.2, lng: -80.8 }],
    ['/place/coords/95/-80.8', { kind: 'app' }],
    ['/place/provider/google/abc', { kind: 'app' }],
    ['/directions?wp=35.2,-80.8,Home&wp=35.3,-80.7,Bank%20of%20America%20Stadium', { kind: 'directions', from: 'Home', to: 'Bank of America Stadium' }],
    ['/directions?wp=here&wp=35.3,-80.7,Work&mode=walking', { kind: 'directions', to: 'Work' }],
    ['/directions', { kind: 'directions' }],
    ['/shared/tok', { kind: 'collection', token: 'tok' }],
    ['/r/tok', { kind: 'route', token: 'tok' }],
    ['/c/tok', { kind: 'canvas', token: 'tok' }],
    ['/library', { kind: 'app' }],
    ['/', { kind: 'app' }],
  ])('%s', (path, expected) => {
    expect(previewTarget(path)).toEqual(expected as never)
  })
})

test('formats route summaries in the reader’s units', () => {
  expect(formatDistance(5000, true)).toBe('3.1 mi')
  expect(formatDistance(50, true)).toBe('164 ft')
  expect(formatDistance(5000, false)).toBe('5.0 km')
  expect(formatDistance(850, false)).toBe('850 m')
  expect(formatDuration(2700)).toBe('45 min')
  expect(formatDuration(3900)).toBe('1 h 5 min')
  expect(formatDuration(7200)).toBe('2 h')
})

test('escapes every value it writes into the page head', () => {
  const meta = cardMeta({
    title: '"><script>alert(1)</script>',
    description: "Tom's & Jerry's",
    url: 'https://map.parchment.app/c/tok',
    image: 'https://map.parchment.app/icons/pwa-512.png',
  })
  expect(meta).not.toContain('<script>')
  expect(meta).toContain('<title>&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;</title>')
  expect(meta).toContain('<meta property="og:description" content="Tom&#39;s &amp; Jerry&#39;s" />')
  expect(meta).toContain('<meta name="twitter:card" content="summary" />')
})
