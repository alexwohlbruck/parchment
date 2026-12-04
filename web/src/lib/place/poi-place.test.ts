import { describe, expect, it } from 'vitest'
import { poiPartialPlace } from './poi-place'

const at = { lng: -73.99, lat: 40.75 }
const now = '2026-03-02T15:00:00.000Z'

describe('poiPartialPlace', () => {
  it('identifies the place by its OSM element and carries the tapped point', () => {
    const place = poiPartialPlace({ poiType: 'node', osmId: 42, name: 'Joe Coffee' }, at, now)
    expect(place).toMatchObject({
      id: 'osm/node/42',
      externalIds: { osm: 'node/42' },
      name: { value: 'Joe Coffee', sourceId: 'osm', timestamp: now },
      geometry: { value: { type: 'point', center: at }, sourceId: 'osm' },
      placeType: { value: 'poi', sourceId: 'osm' },
    })
  })

  it('leaves the name out for an unnamed feature', () => {
    expect(poiPartialPlace({ poiType: 'way', osmId: '7' }, at, now).name).toBeUndefined()
  })
})
