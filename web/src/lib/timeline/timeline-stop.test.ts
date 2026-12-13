import { describe, expect, it } from 'vitest'
import { AppRoute } from '@/router/app-route'
import { timelineStopRoute } from './timeline-stop'

const bookmarks: Record<string, { externalIds: Record<string, string> }> = {
  home: { externalIds: { osm: 'way/42', google: 'g1' } },
  pin: { externalIds: { coords: '35.2/-80.8' } },
  bare: { externalIds: {} },
}
const find = (id: string) => bookmarks[id]

describe('timelineStopRoute', () => {
  it('opens the saved place a stay was at', () => {
    expect(timelineStopRoute({ bookmarkId: 'home' }, find)).toEqual({
      name: AppRoute.PLACE,
      params: { type: 'way', id: '42' },
    })
  })

  it('opens a dropped pin at its coordinates', () => {
    expect(timelineStopRoute({ bookmarkId: 'pin' }, find)).toEqual({
      name: AppRoute.PLACE_COORDS,
      params: { lat: '35.2', lng: '-80.8' },
    })
  })

  it('returns null for a stay with no saved place', () => {
    expect(timelineStopRoute({}, find)).toBeNull()
  })

  it('returns null when the bookmark is unknown or has no id to open', () => {
    expect(timelineStopRoute({ bookmarkId: 'gone' }, find)).toBeNull()
    expect(timelineStopRoute({ bookmarkId: 'bare' }, find)).toBeNull()
  })
})
