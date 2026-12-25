import { shiftTimes } from './time'

/** Mixed-mode plans for `--plan`, each the only trip in its mode: the recorded park and ride, and others made from the recordings. */
export const PLAN_VARIANTS = ['transfer', 'park-and-ride', 'bike-transit', 'bikeshare-transit', 'walk-to-car'] as const
export type PlanVariant = (typeof PLAN_VARIANTS)[number]

type Point = { lat: number; lng: number }
// The recorded wire shape; these transforms only move fields around.
type Segment = Record<string, any>
type Plan = { request?: unknown; metadata?: unknown; trips: { trip: Record<string, any>; score?: unknown; rank?: number }[] }

const TRANSFER_STOP = 7
const TRANSFER_WALK_S = 120
const TRANSFER_WAIT_S = 120
const DOCK = { stationName: 'Tryon St & 35th St', toStationName: 'Tryon St & 36th St', availableDocks: 6, vehicleType: 'bike' }

/** The mode the variant's plan answers, and the plan, from the recorded transit and driving plans. */
export function variantPlan(variant: PlanVariant, transit: Plan, driving: Plan): { mode: string; plan: Plan } {
  switch (variant) {
    case 'transfer': return { mode: 'transit', plan: withTrip(transit, transfer(busTrip(transit))) }
    case 'park-and-ride': return { mode: 'transit', plan: withTrip(transit, recordedTrip(transit, 'driving,walking,transit,walking')) }
    case 'bike-transit': return { mode: 'transit', plan: withTrip(transit, bikeFirst(busTrip(transit), false)) }
    case 'bikeshare-transit': return { mode: 'transit', plan: withTrip(transit, bikeFirst(busTrip(transit), true)) }
    case 'walk-to-car': return { mode: 'driving', plan: withTrip(driving, walkToCar(structuredClone(driving.trips[0].trip))) }
  }
}

function withTrip(plan: Plan, trip: Record<string, any>): Plan {
  return { ...plan, trips: [{ trip, score: 1, rank: 1 }] }
}

function recordedTrip(transit: Plan, modes: string): Record<string, any> {
  const found = transit.trips.find(({ trip }) => (trip.segments as Segment[]).map((s) => s.mode).join() === modes)
  return structuredClone(found!.trip)
}

/** The recorded walk, bus and walk. */
const busTrip = (transit: Plan) => recordedTrip(transit, 'walking,transit,walking')

const ms = (iso: string) => Date.parse(iso)
const iso = (time: number) => new Date(time).toISOString()

function nearestIndex(points: Point[], to: Point) {
  let best = 0
  points.forEach((p, i) => {
    if ((p.lat - to.lat) ** 2 + (p.lng - to.lng) ** 2 < (points[best].lat - to.lat) ** 2 + (points[best].lng - to.lng) ** 2) best = i
  })
  return best
}

function step(type: string, text: string, at: Point, distance: number, duration: number, modifier?: string) {
  return { type, ...(modifier ? { modifier } : {}), text, coordinate: at, distance, duration }
}

/** The bus split at its 8th stop: off one line, a short walk, and on a second line two minutes later. */
function transfer(trip: Record<string, any>) {
  const [walkIn, ride, walkOut] = trip.segments as Segment[]
  const details = ride.details.transitDetails
  const stops = details.stops as (Point & Record<string, any>)[]
  const at = stops[TRANSFER_STOP]
  const cut = nearestIndex(ride.geometry, at.location)
  const across = { lat: at.location.lat + 0.0003, lng: at.location.lng + 0.0002 }
  const arrive = ms(at.arrivalTime ?? at.departureTime)
  const shift = (TRANSFER_WALK_S + TRANSFER_WAIT_S) * 1000

  const first: Segment = {
    ...ride,
    geometry: ride.geometry.slice(0, cut + 1),
    endTime: iso(arrive),
    duration: (arrive - ms(ride.startTime)) / 1000,
    end: { location: at.location, type: 'via', label: at.name },
    details: { transitDetails: { ...details, stops: stops.slice(0, TRANSFER_STOP + 1), arrivalStop: at } },
  }
  const walk: Segment = {
    segmentIndex: 2, mode: 'walking', legIndex: 0, start: first.end, end: { location: across, type: 'via', label: `${at.name} (Sprinter)` },
    startTime: iso(arrive), endTime: iso(arrive + TRANSFER_WALK_S * 1000), duration: TRANSFER_WALK_S, distance: 40, waitSeconds: 0,
    geometry: [at.location, across],
    instructions: [step('depart', `Walk to ${at.name}`, at.location, 40, TRANSFER_WALK_S), step('arrive', 'Arrive at the stop', across, 0, 0)],
  }
  const later = shiftTimes({ second: { ...ride }, walkOut }, shift)
  const onward = stops.slice(TRANSFER_STOP).map((stop) => shiftTimes(stop, shift))
  const second: Segment = {
    ...later.second,
    segmentIndex: 3,
    lineName: 'Sprinter', lineColor: '#7C3AED', lineTextColor: '#FFFFFF',
    geometry: [across, ...ride.geometry.slice(cut)],
    start: walk.end,
    startTime: iso(arrive + shift),
    duration: (ms(later.second.endTime) - arrive - shift) / 1000 + TRANSFER_WAIT_S,
    waitSeconds: TRANSFER_WAIT_S,
    details: {
      transitDetails: {
        ...details,
        shortName: 'Sprinter', route: { ...details.route, id: 'sprinter', shortName: 'Sprinter', color: '7C3AED', textColor: 'FFFFFF' },
        trip: { ...details.trip, id: `${details.trip?.id ?? 'trip'}-sprinter` },
        stops: onward, departureStop: onward[0], arrivalStop: onward.at(-1),
      },
    },
  }
  trip.segments = [walkIn, first, walk, second, { ...later.walkOut, segmentIndex: 4 }]
  trip.latestEndTime = later.walkOut.endTime
  trip.tripStats = { ...trip.tripStats, totalDuration: (trip.tripStats?.totalDuration ?? 0) + shift / 1000 }
  return trip
}

/** Riding to the stop instead of walking: the rider's own bike, locked at the stop, or a share bike from a dock near home. */
function bikeFirst(trip: Record<string, any>, shared: boolean) {
  const [walkIn, ...rest] = trip.segments as Segment[]
  if (!shared) {
    trip.segments = [{ ...walkIn, mode: 'biking', ownership: 'personal', duration: walkIn.duration / 3 }, ...rest]
    return trip
  }
  const split = 3
  const dock = walkIn.geometry[split]
  const walkSeconds = 60
  const walk: Segment = {
    ...walkIn, geometry: walkIn.geometry.slice(0, split + 1), duration: walkSeconds, distance: 60,
    endTime: iso(ms(walkIn.startTime) + walkSeconds * 1000), end: { location: dock, type: 'via', label: DOCK.stationName },
    instructions: [step('depart', `Walk to ${DOCK.stationName}`, walkIn.geometry[0], 60, walkSeconds), step('arrive', 'Arrive at the dock', dock, 0, 0)],
  }
  const bike: Segment = {
    ...walkIn, segmentIndex: 1, mode: 'biking', ownership: 'shared', sharedMobilityDetails: DOCK,
    geometry: walkIn.geometry.slice(split), startTime: walk.endTime, start: walk.end,
    duration: (walkIn.duration - walkSeconds) / 3, distance: walkIn.distance - 60,
    instructions: (walkIn.instructions as Segment[]).filter((s) => nearestIndex(walkIn.geometry, s.coordinate) >= split),
  }
  trip.segments = [walk, bike, ...rest]
  return trip
}

/** A walk to where the car is parked before the drive. */
function walkToCar(trip: Record<string, any>) {
  const [drive, ...rest] = trip.segments as Segment[]
  const car = drive.geometry[0] as Point
  const from = { lat: car.lat + 0.0012, lng: car.lng }
  const seconds = 100
  const start = ms(drive.startTime) - seconds * 1000
  const walk: Segment = {
    segmentIndex: 0, mode: 'walking', legIndex: 0, start: { location: from, type: 'origin', label: 'Home' },
    end: { location: car, type: 'via', label: 'Your car' }, startTime: iso(start), endTime: drive.startTime,
    duration: seconds, distance: 135, waitSeconds: 0, geometry: [from, car],
    instructions: [step('depart', 'Walk south to your car', from, 135, seconds), step('arrive', 'Arrive at your car', car, 0, 0)],
  }
  trip.segments = [walk, { ...drive, segmentIndex: 1 }, ...rest]
  trip.earliestStartTime = iso(start)
  return trip
}
