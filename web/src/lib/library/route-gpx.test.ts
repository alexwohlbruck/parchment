import { describe, expect, test } from 'vitest'
import { parseGeoData } from '@/lib/geo-file/geo-read'
import { routeGpx } from './route-gpx'
import { trackFromCollection } from './route-import'

const route = {
  name: 'Creek & ridge',
  mode: 'cycling' as const,
  body: {
    waypoints: [{ lat: 1, lng: 2, name: 'Trailhead' }, { lat: 1.1, lng: 2.1 }],
    geometry: [[2, 1], [2.05, 1.02], [2.1, 1.1]] as Array<[number, number]>,
    elevation: [100, 120, 110],
  },
}

describe('routeGpx', () => {
  const gpx = routeGpx(route)

  test('writes the waypoints as a route before the track', () => {
    expect(gpx).toContain('<rte><name>Creek &amp; ridge</name><rtept lat="1" lon="2"><name>Trailhead</name></rtept>')
    expect(gpx.indexOf('<rte>')).toBeLessThan(gpx.indexOf('<trk>'))
  })

  test('the track reads back with its elevation', () => {
    const track = trackFromCollection(parseGeoData(gpx, 'r.gpx').collection, 'r')
    expect(track?.positions).toEqual([[2, 1, 100], [2.05, 1.02, 120], [2.1, 1.1, 110]])
  })
})
