import type { MultimodalTripResponse } from '../../../server/src/types/trip.types'
import type { Serialized } from '../../../server/src/types/wire.types'
import { shiftTimes } from './time'

// Trips the recordings lack, cut from them with `--multimodal`: a ride with a transfer, a bike to the bus, and the walk
// to the car before a drive that parks short of the door. The recorded park and ride stays as it is.

type Trips = Serialized<MultimodalTripResponse>
type Point = { lat: number; lng: number }
// The recorded segments are planner JSON; their shape is read loosely here, as the apps read it.
type Segment = Record<string, any>
type Candidate = Trips['trips'][number]

const EARTH_M = 6_371_000
const TRANSFER_WAIT_S = 300
const TRANSFER_WALK_S = 60
const WALK_TO_CAR_M = 150
const PARK_AND_WALK_M = 250

function metres(a: Point, b: Point) {
  const rad = Math.PI / 180
  const x = (b.lng - a.lng) * rad * Math.cos(((a.lat + b.lat) / 2) * rad)
  const y = (b.lat - a.lat) * rad
  return Math.hypot(x, y) * EARTH_M
}

function east(point: Point, m: number): Point {
  return { lat: point.lat, lng: point.lng + m / (EARTH_M * Math.cos((point.lat * Math.PI) / 180)) * (180 / Math.PI) }
}

const later = (iso: string, seconds: number) => new Date(Date.parse(iso) + seconds * 1000).toISOString()

function lineLength(line: Point[]) {
  return line.slice(1).reduce((sum, point, i) => sum + metres(line[i], point), 0)
}

/** The index of the vertex [m] metres along [line]. */
function indexAt(line: Point[], m: number) {
  let walked = 0
  for (let i = 1; i < line.length; i++) {
    walked += metres(line[i - 1], line[i])
    if (walked >= m) return i
  }
  return line.length - 1
}

function nearestIndex(line: Point[], point: Point) {
  return line.reduce((best, p, i) => (metres(p, point) < metres(line[best], point) ? i : best), 0)
}

function walk(line: Point[], startTime: string, seconds: number, from: string, to: string, extra: Segment = {}): Segment {
  return {
    mode: 'walking',
    startTime,
    endTime: later(startTime, seconds),
    duration: seconds,
    distance: lineLength(line),
    geometry: line,
    instructions: [
      { type: 'continue', text: `Walk to ${from}`, coordinate: line[0], distance: lineLength(line), duration: seconds },
      { type: 'destination', text: `Arrive at ${to}`, coordinate: line[line.length - 1], distance: 0, duration: 0 },
    ],
    end: { location: line[line.length - 1], label: to },
    legIndex: 0,
    ...extra,
  }
}

/** Every time in a segment, and its stops', [seconds] later. */
function shifted(segment: Segment, seconds: number): Segment {
  const move = (value: unknown): unknown => {
    if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T/.test(value)) return later(value, seconds)
    if (Array.isArray(value)) return value.map(move)
    if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).map(([key, item]) => [key, move(item)]))
    return value
  }
  return move(segment) as Segment
}

function withSegments(candidate: Candidate, segments: Segment[], addedSeconds: number): Candidate {
  const trip = candidate.trip as Segment
  return {
    ...candidate,
    trip: {
      ...trip,
      segments: segments.map((segment, i) => ({ ...segment, segmentIndex: i })),
      tripStats: { ...trip.tripStats, totalDuration: trip.tripStats.totalDuration + addedSeconds },
      latestEndTime: later(trip.latestEndTime, addedSeconds),
      departureProfile: undefined,
    },
  } as Candidate
}

/** The ride split at its middle stop: off the 11, across the street, and on the 16 five minutes later. */
function transfer(candidate: Candidate): Candidate {
  const [toStop, ride, onFoot] = (candidate.trip as Segment).segments as Segment[]
  const details = ride.details.transitDetails
  const stops: Segment[] = details.stops
  const k = Math.floor(stops.length / 2)
  const changeAt = stops[k]
  const line: Point[] = ride.geometry
  const split = nearestIndex(line, changeAt.location)
  const firstLine = line.slice(0, split + 1)
  const across = east(changeAt.location, 40)
  const offFirst = changeAt.arrivalTime ?? changeAt.departureTime
  const boardSecond = later(offFirst, TRANSFER_WAIT_S)
  const secondStop = { id: `${changeAt.id}-16`, name: `${changeAt.name} (16)`, location: across, departureTime: boardSecond }
  const firstRide = {
    ...ride,
    endTime: offFirst,
    duration: (Date.parse(offFirst) - Date.parse(ride.startTime)) / 1000,
    distance: lineLength(firstLine),
    geometry: firstLine,
    end: { location: changeAt.location, label: changeAt.name },
    details: { transitDetails: { ...details, stops: stops.slice(0, k + 1), arrivalStop: { ...changeAt, arrivalTime: offFirst } } },
  }
  const crossing = walk([changeAt.location, across], offFirst, TRANSFER_WAIT_S, secondStop.name, secondStop.name, { waitSeconds: TRANSFER_WAIT_S - TRANSFER_WALK_S })
  const rest = stops.slice(k + 1).map((stop) => shifted(stop, TRANSFER_WAIT_S))
  const secondLine = [across, ...line.slice(split + 1)]
  const secondRide = {
    ...shifted(ride, TRANSFER_WAIT_S),
    startTime: boardSecond,
    duration: (Date.parse(later(ride.endTime, TRANSFER_WAIT_S)) - Date.parse(boardSecond)) / 1000,
    distance: lineLength(secondLine),
    geometry: secondLine,
    start: { location: across, label: secondStop.name },
    details: {
      transitDetails: {
        ...details,
        trip: { id: `${details.trip.id}-16`, headsign: 'Uptown' },
        shortName: '16',
        headsign: 'Uptown',
        route: { ...details.route, shortName: '16', longName: 'Sixteen', color: 'D2691E', textColor: 'FFFFFF' },
        stops: [secondStop, ...rest],
        departureStop: secondStop,
        arrivalStop: rest[rest.length - 1],
      },
    },
  }
  return withSegments(candidate, [toStop, firstRide, crossing, secondRide, shifted(onFoot, TRANSFER_WAIT_S)], TRANSFER_WAIT_S)
}

/** The walk to the stop ridden on a bike instead, at three times the pace, leaving later to board the same run. */
function bikeToTransit(candidate: Candidate): Candidate {
  const [toStop, ...rest] = (candidate.trip as Segment).segments as Segment[]
  const seconds = Math.round(toStop.duration / 3)
  const ride = { ...toStop, mode: 'biking', ownership: 'personal', startTime: later(toStop.endTime, -seconds), duration: seconds, edgeSegments: undefined }
  return withSegments(candidate, [ride, ...rest], 0)
}

/** The drive with the walk to the car before it and from the car park after, as the planner gives with a located car. */
function walkDriveWalk(candidate: Candidate): Candidate {
  const [drive] = (candidate.trip as Segment).segments as Segment[]
  const line: Point[] = drive.geometry
  const total = lineLength(line)
  const from = indexAt(line, WALK_TO_CAR_M)
  const to = indexAt(line, total - PARK_AND_WALK_M)
  const toCarSeconds = Math.round(WALK_TO_CAR_M / 1.3)
  const fromLotSeconds = Math.round(PARK_AND_WALK_M / 1.3)
  const driveLine = line.slice(from, to + 1)
  const driveSeconds = Math.round(drive.duration * (lineLength(driveLine) / total))
  const start = drive.startTime
  const toCar = walk(line.slice(0, from + 1), start, toCarSeconds, 'your car', 'your car')
  const parked = later(start, toCarSeconds + driveSeconds)
  const kept = (drive.instructions as Segment[]).filter((step) => {
    const at = nearestIndex(line, step.coordinate)
    return at > from && at < to
  })
  const marks = [driveLine[0], ...kept.map((step) => step.coordinate), driveLine[driveLine.length - 1]]
  const ats = marks.map((point) => nearestIndex(driveLine, point))
  // Each step's distance runs to the next one along the shortened drive, as the planner measures it.
  const legTo = (i: number) => lineLength(driveLine.slice(ats[i], ats[i + 1] + 1))
  const steps = kept.map((step, i) => ({ ...step, distance: legTo(i + 1) }))
  const driving = {
    ...drive,
    startTime: toCar.endTime,
    endTime: parked,
    duration: driveSeconds,
    distance: lineLength(driveLine),
    geometry: driveLine,
    instructions: [
      { type: 'continue', text: 'Drive', coordinate: driveLine[0], distance: legTo(0), duration: 0 },
      ...steps,
      { type: 'destination', text: 'Arrive at the car park', coordinate: driveLine[driveLine.length - 1], distance: 0, duration: 0 },
    ],
    edgeSegments: undefined,
    laneGeometry: undefined,
    end: { location: driveLine[driveLine.length - 1], label: 'Car park' },
  }
  const fromLot = walk(line.slice(to), parked, fromLotSeconds, drive.end?.label ?? 'your destination', drive.end?.label ?? 'your destination')
  return withSegments(candidate, [toCar, driving, fromLot], toCarSeconds + fromLotSeconds - (drive.duration - driveSeconds))
}

/** [candidate] moved to leave when [like] does, so every choice can be taken now. */
function leavingWith(candidate: Candidate, like: Candidate): Candidate {
  return shiftTimes(candidate, Date.parse(like.trip.earliestStartTime) - Date.parse(candidate.trip.earliestStartTime))
}

/** The recorded plans with the cut trips first: transit offers the transfer, park and ride and bike; driving walks to the car. */
export function multimodalTrips(recorded: Record<string, Trips>): Record<string, Trips> {
  const transit = recorded.transit
  const driving = recorded.driving
  const parkAndRide = transit.trips[1]
  const cut = [transfer(transit.trips[0]), parkAndRide, bikeToTransit(transit.trips[0])]
  return {
    ...recorded,
    transit: { ...transit, trips: cut.map((trip) => leavingWith(trip, parkAndRide)) },
    driving: { ...driving, trips: [walkDriveWalk(driving.trips[0]), ...driving.trips] },
  }
}
