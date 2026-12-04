import { describe, expect, test } from 'bun:test'
import { adaptNoteFeature } from './osm-note'

describe('adaptNoteFeature', () => {
  test('flattens a GeoJSON note feature', () => {
    const note = adaptNoteFeature({
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [-80.8, 35.2] },
      properties: {
        id: 4242,
        status: 'open',
        date_created: '2026-01-01 00:00:00 UTC',
        closed_at: null,
        comments: [{ date: 'd', uid: 7, user: 'mapper', action: 'opened', text: 'Pothole', html: '<p>Pothole</p>' }],
      },
    })
    expect<unknown>(note).toEqual({
      id: 4242,
      lat: 35.2,
      lng: -80.8,
      status: 'open',
      comments: [{ date: 'd', uid: 7, user: 'mapper', action: 'opened', text: 'Pothole' }],
      createdAt: '2026-01-01 00:00:00 UTC',
      closedAt: null,
    })
  })

  test('prefers explicit lat and lon and tolerates a bare properties object', () => {
    const note = adaptNoteFeature({ id: 1, lat: 1.5, lon: 2.5, status: 'closed' })
    expect(note.lat).toBe(1.5)
    expect(note.lng).toBe(2.5)
    expect(note.comments).toEqual([])
  })
})
