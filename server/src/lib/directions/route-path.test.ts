import { describe, expect, test } from 'bun:test'
import { compactEdges, cuesOf, pathFromTrip } from './route-path'

describe('pathFromTrip', () => {
  test('joins nested legs into one path, keeping elevation and the trip totals', () => {
    const path = pathFromTrip({
      segments: [
        {
          mode: 'walking',
          geometry: [{ lat: 1, lng: 2, elevation: 10 }, { lat: 1.1, lng: 2.1, elevation: 12 }],
          distance: 100,
          duration: 60,
          totalElevationGain: 2,
        },
        {
          mode: 'biking',
          details: {
            multimodalSegments: [
              { mode: 'biking', geometry: [{ lat: 1.2, lng: 2.2 }], distance: 900, duration: 240 },
            ],
          },
          totalElevationGain: 30,
          totalElevationLoss: 5,
        },
      ],
      tripStats: { totalDistance: 1000, totalDuration: 300 },
    })
    expect(path.geometry).toEqual([[2, 1], [2.1, 1.1], [2.2, 1.2]])
    expect(path.elevation).toEqual([10, 12, 0])
    expect(path.segments.map((segment) => segment.mode)).toEqual(['walking', 'biking'])
    expect(path.stats).toEqual({ distance: 1000, duration: 300, elevationGain: 32, elevationLoss: 5 })
  })

  test('leaves elevation out when the engine gave none', () => {
    const path = pathFromTrip({ segments: [{ mode: 'biking', geometry: [{ lat: 1, lng: 2 }] }] })
    expect(path.elevation).toBeUndefined()
    expect(path.stats).toEqual({ distance: 0, duration: 0, elevationGain: undefined, elevationLoss: undefined })
  })

  test('keeps each leg\'s edges and cues, and omits them when the engine gave none', () => {
    const path = pathFromTrip({
      segments: [
        {
          mode: 'biking',
          geometry: [{ lat: 1, lng: 2 }, { lat: 1.1, lng: 2.1 }],
          edgeSegments: [{ startDistance: 0, endDistance: 50, surface: 'gravel', osmWayId: 9 }],
          instructions: [{ type: 'start', text: 'Head north', coordinate: { lat: 1, lng: 2 }, distance: 50, duration: 10 }],
        },
        { mode: 'walking', geometry: [{ lat: 1.1, lng: 2.1 }] },
      ],
    })
    expect(path.segments[0].edges).toEqual([{ startDistance: 0, endDistance: 50, surface: 'gravel' }])
    expect(path.segments[0].cues).toEqual([{ type: 'start', text: 'Head north', coordinate: [2, 1], startDistance: 0 }])
    expect(path.segments[1]).not.toHaveProperty('edges')
    expect(path.segments[1]).not.toHaveProperty('cues')
  })
})

describe('compactEdges', () => {
  test('merges touching neighbours with the same attributes and rounds numbers', () => {
    expect(compactEdges([
      { startDistance: 0, endDistance: 10.04, surface: 'paved', averageSlope: 2.04, osmWayId: 1 },
      { startDistance: 10.04, endDistance: 30, surface: 'paved', averageSlope: 2, osmWayId: 2 },
      { startDistance: 30, endDistance: 40, surface: 'gravel', averageSlope: 2 },
    ])).toEqual([
      { startDistance: 0, endDistance: 30, surface: 'paved', averageSlope: 2 },
      { startDistance: 30, endDistance: 40, surface: 'gravel', averageSlope: 2 },
    ])
  })
})

describe('cuesOf', () => {
  test('places each cue at the distance travelled before it', () => {
    const cues = cuesOf([
      { type: 'start', text: 'Head east', coordinate: { lat: 0, lng: 0 }, distance: 120, duration: 30 },
      { type: 'turn', modifier: 'left', streetName: 'Main St', text: 'Turn left onto Main St', coordinate: { lat: 0, lng: 1 }, distance: 80, duration: 20 },
      { type: 'destination', text: 'Arrive', coordinate: { lat: 1, lng: 1 }, distance: 0, duration: 0 },
    ])
    expect(cues.map(cue => cue.startDistance)).toEqual([0, 120, 200])
    expect(cues[1]).toMatchObject({ modifier: 'left', streetName: 'Main St', coordinate: [1, 0] })
  })
})
