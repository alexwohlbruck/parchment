import { describe, expect, it } from 'vitest'
import { readGoogleTakeout } from './google-takeout'

const LIST_CSV = [
  'Title,Note,URL,Tags,Comment',
  ',,,,',
  `"Katz's Delicatessen","Pastrami, obviously",https://www.google.com/maps/place/Katz's+Delicatessen/data=!4m2!3m1!1s0x89c2598b4a8b9f15:0x10,,`,
  '"40.7128,-74.006",,"https://www.google.com/maps/search/40.7128,-74.006",,',
].join('\n')

const STARRED = JSON.stringify({
  type: 'FeatureCollection',
  features: [
    {
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [-73.987353, 40.7223431] },
      properties: {
        google_maps_url: 'http://maps.google.com/?cid=42',
        location: { name: 'Russ & Daughters', address: '179 E Houston St' },
      },
    },
    {
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [0, 0] },
      properties: { google_maps_url: 'http://maps.google.com/?cid=43', location: { name: 'No position' } },
    },
    {
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [0, 0] },
      properties: { google_maps_url: 'http://maps.google.com/?q=0,0', location: { name: 'Pin at 0,0' } },
    },
  ],
})

const LABELED = JSON.stringify({
  type: 'FeatureCollection',
  features: [
    { type: 'Feature', geometry: { coordinates: [-80.84, 35.22] }, properties: { name: 'Home', address: '1 Main St' } },
    { type: 'Feature', geometry: { coordinates: [-80.85, 35.23] }, properties: { name: 'Climbing gym', address: '2 Rock Rd' } },
  ],
})

const REVIEWS = JSON.stringify({
  type: 'FeatureCollection',
  features: [{ type: 'Feature', geometry: { coordinates: [1, 2] }, properties: { google_maps_url: 'x', five_star_rating_published: 5 } }],
})

describe('readGoogleTakeout', () => {
  it('turns each saved-list CSV into a list named after the file', () => {
    const { lists } = readGoogleTakeout([{ path: 'Takeout/Saved/Want to go.csv', text: LIST_CSV }])
    expect(lists).toHaveLength(1)
    expect(lists[0].name).toBe('Want to go')
    expect(lists[0].entries).toEqual([
      expect.objectContaining({ name: "Katz's Delicatessen", note: 'Pastrami, obviously', googleCid: '16' }),
      expect.objectContaining({ name: '40.7128,-74.006', lat: 40.7128, lng: -74.006, pin: true }),
    ])
  })

  it('reads starred places with their position, leaving out 0,0', () => {
    const { lists } = readGoogleTakeout([{ path: 'Takeout/Maps (your places)/Saved Places.json', text: STARRED }])
    expect(lists[0].kind).toBe('starred')
    expect(lists[0].entries[0]).toMatchObject({ name: 'Russ & Daughters', googleCid: '42', lat: 40.7223431, lng: -73.987353, address: '179 E Houston St' })
    expect(lists[0].entries[1]).toMatchObject({ name: 'No position', googleCid: '43' })
    expect(lists[0].entries[1].lat).toBeUndefined()
    expect(lists[0].entries[2]).toEqual({ key: expect.any(String), name: 'Pin at 0,0' })
    expect(lists[0].entries[0].pin).toBeUndefined()
  })

  it('reads labeled places as Home, Work or a custom label', () => {
    const { labeled, lists } = readGoogleTakeout([{ path: 'Takeout/Maps/My labeled places/Labeled places.json', text: LABELED }])
    expect(lists).toHaveLength(0)
    expect(labeled.map(entry => [entry.name, entry.label])).toEqual([['Home', 'home'], ['Climbing gym', 'custom']])
  })

  it('skips reviews and files it does not know', () => {
    const source = readGoogleTakeout([
      { path: 'Takeout/Maps (your places)/Reviews.json', text: REVIEWS },
      { path: 'Takeout/archive_browser.json', text: '{"not":"geo"}' },
      { path: 'Takeout/Other.csv', text: 'a,b\n1,2' },
    ])
    expect(source).toEqual({ lists: [], labeled: [] })
  })
})
