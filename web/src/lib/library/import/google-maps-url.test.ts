import { describe, expect, it } from 'vitest'
import { isCoordinateName, readGoogleMapsUrl } from './google-maps-url'

describe('readGoogleMapsUrl', () => {
  it('reads the cid from the hex feature id in a place link', () => {
    const url = "https://www.google.com/maps/place/Katz's+Delicatessen/data=!4m2!3m1!1s0x89c2598b4a8b9f15:0x3a7a2c1ff0c3d9f4"
    expect(readGoogleMapsUrl(url)).toEqual({ cid: BigInt('0x3a7a2c1ff0c3d9f4').toString() })
  })

  it('reads a cid link as is', () => {
    expect(readGoogleMapsUrl('http://maps.google.com/?cid=4214305287469451764')).toEqual({ cid: '4214305287469451764' })
  })

  it('reads a dropped pin as coordinates', () => {
    expect(readGoogleMapsUrl('https://www.google.com/maps/search/40.7223431,-73.987353')).toEqual({ lat: 40.7223431, lng: -73.987353 })
    expect(readGoogleMapsUrl('https://maps.google.com/?q=-33.8568,151.2153')).toEqual({ lat: -33.8568, lng: 151.2153 })
  })

  it('gives nothing for a link it cannot place', () => {
    expect(readGoogleMapsUrl('https://www.google.com/maps/search/pizza')).toEqual({})
    expect(readGoogleMapsUrl('not a url')).toEqual({})
  })
})

describe('isCoordinateName', () => {
  it('spots a dropped pin named after its coordinates', () => {
    expect(isCoordinateName('40.7411,-73.9897')).toBe(true)
    expect(isCoordinateName('Pier 40')).toBe(false)
  })
})
