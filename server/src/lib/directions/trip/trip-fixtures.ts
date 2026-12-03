/** Partial trips and legs for tests of the trip helpers. */
export const at = (lat: number, lng: number): any => ({ location: { lat, lng } })
export const seg = (mode: string, extra: Record<string, any> = {}): any => ({
  mode,
  start: at(40, -74),
  end: at(40.01, -74),
  startTime: '2026-01-01T10:00:00.000Z',
  endTime: '2026-01-01T10:10:00.000Z',
  duration: 600,
  distance: 1000,
  ...extra,
})
export const trip = (segments: any[], extra: Record<string, any> = {}): any => ({
  segments,
  earliestStartTime: segments[0]?.startTime,
  latestEndTime: segments[segments.length - 1]?.endTime,
  tripStats: { totalDuration: 600, totalDistance: 1000 },
  ...extra,
})
export const ride = (stops: string[], route: string, extra: Record<string, any> = {}): any =>
  seg('transit', {
    details: {
      transitDetails: {
        stops: stops.map((id) => ({ id })),
        route: { id: route, shortName: route, type: 'subway' },
        trip: { direction: 0 },
      },
    },
    ...extra,
  })
