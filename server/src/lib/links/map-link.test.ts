import { describe, expect, test } from 'bun:test'
import { findMapLink, isShortLink, parseMapLink } from './map-link'

describe('parseMapLink', () => {
  test('a Google place link takes the pin over the viewport, with its name', () => {
    expect(
      parseMapLink('https://www.google.com/maps/place/Romare+Bearden+Park/@35.2240,-80.8480,17z/data=!3m1!4b1!4m6!3m5!1s0x0:0x0!8m2!3d35.2236!4d-80.8471'),
    ).toEqual({ intent: 'place', lat: 35.2236, lng: -80.8471, name: 'Romare Bearden Park' })
  })

  test('a bare Google viewport is a point', () => {
    expect(parseMapLink('https://www.google.com/maps/@35.22,-80.84,15z')).toEqual({ intent: 'place', lat: 35.22, lng: -80.84 })
  })

  test('Google q and ll carry a coordinate or a search', () => {
    expect(parseMapLink('https://maps.google.com/?q=35.22,-80.84')).toEqual({ intent: 'place', lat: 35.22, lng: -80.84 })
    expect(parseMapLink('https://maps.google.com/maps?q=loc:35.22,-80.84')).toEqual({ intent: 'place', lat: 35.22, lng: -80.84 })
    expect(parseMapLink('https://maps.google.com/?ll=35.22,-80.84')).toEqual({ intent: 'place', lat: 35.22, lng: -80.84 })
    expect(parseMapLink('https://www.google.com/maps/search/?api=1&query=1600+Amphitheatre+Pkwy')).toEqual({ intent: 'place', query: '1600 Amphitheatre Pkwy' })
  })

  test('Google directions go to the destination', () => {
    expect(parseMapLink('https://maps.google.com/?saddr=Home&daddr=35.22,-80.84')).toEqual({ intent: 'directions', lat: 35.22, lng: -80.84 })
    expect(parseMapLink('https://www.google.com/maps/dir/?api=1&destination=Charlotte+Airport')).toEqual({ intent: 'directions', query: 'Charlotte Airport' })
    expect(parseMapLink('https://www.google.com/maps/dir/Uptown/Charlotte+Airport/@35.2,-80.9,12z/data=!4m2')).toEqual({ intent: 'directions', query: 'Charlotte Airport' })
  })

  test('Apple links read ll, coordinate, q, address and daddr', () => {
    expect(parseMapLink('https://maps.apple.com/?ll=35.22,-80.84&q=Coffee')).toEqual({ intent: 'place', lat: 35.22, lng: -80.84, name: 'Coffee' })
    expect(parseMapLink('https://maps.apple.com/place?coordinate=35.22,-80.84&name=Bank')).toEqual({ intent: 'place', lat: 35.22, lng: -80.84, name: 'Bank' })
    expect(parseMapLink('https://maps.apple.com/?address=1+Main+St,+Charlotte')).toEqual({ intent: 'place', query: '1 Main St, Charlotte' })
    expect(parseMapLink('https://maps.apple.com/?daddr=35.22,-80.84')).toEqual({ intent: 'directions', lat: 35.22, lng: -80.84 })
    expect(parseMapLink('https://maps.apple.com/?auid=123&ll=35.22,-80.84')).toEqual({ intent: 'place', lat: 35.22, lng: -80.84 })
  })

  test('other links, out-of-range points and empty links name nothing', () => {
    expect(parseMapLink('https://example.com/maps/@35,-80,10z')).toBeNull()
    expect(parseMapLink('https://www.google.com/search?q=maps')).toBeNull()
    expect(parseMapLink('https://maps.apple.com/')).toBeNull()
    expect(parseMapLink('not a link')).toBeNull()
    expect(parseMapLink('https://maps.google.com/?q=95,-80')).toEqual({ intent: 'place', query: '95,-80' })
    expect(parseMapLink('https://maps.app.goo.gl/abc')).toBeNull()
  })
})

describe('isShortLink', () => {
  test('maps.app.goo.gl and goo.gl/maps are followed', () => {
    expect(isShortLink(new URL('https://maps.app.goo.gl/abc'))).toBe(true)
    expect(isShortLink(new URL('https://goo.gl/maps/abc'))).toBe(true)
    expect(isShortLink(new URL('https://goo.gl/xyz'))).toBe(false)
    expect(isShortLink(new URL('https://maps.google.com/?q=1,2'))).toBe(false)
  })
})

describe('findMapLink', () => {
  test('finds the map link in shared text', () => {
    expect(findMapLink('Romare Bearden Park\nhttps://maps.app.goo.gl/Xyz123')).toBe('https://maps.app.goo.gl/Xyz123')
    expect(findMapLink('see https://example.com and https://maps.apple.com/?ll=1,2')).toBe('https://maps.apple.com/?ll=1,2')
    expect(findMapLink('no links')).toBeNull()
  })
})
