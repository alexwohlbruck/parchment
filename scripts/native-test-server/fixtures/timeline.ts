import type {
  LocationHistory,
  LocationHistoryDailyStats,
  LocationHistoryEntry,
  LocationHistorySegment,
  LocationHistoryTransitLeg,
  PlaceVisitHistory,
} from '../../../server/src/types/location-history.types'
import { TravelMode, type Coordinate } from '../../../server/src/types/unified-routing.types'
import { flightArc } from '../../../server/src/lib/location/flight-detection'
import { IntegrationId } from '../../../server/src/types/integration.enums'
import { AMELIES, DISCOVERY_PLACE, HOME, OPTIMIST_HALL } from './locations'
import { recordedPlace, recordedTrips } from './places'

const SOURCE = { integrationId: IntegrationId.DAWARICH }
const DAY = 86_400_000

/** Minutes east of UTC that `zone` keeps at `at`. */
function zoneOffset(zone: string, at: Date): number {
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-US', { timeZone: zone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
      .formatToParts(at)
      .map((part) => [part.type, part.value]),
  )
  const local = Date.UTC(+parts.year, +parts.month - 1, +parts.day, +parts.hour, +parts.minute)
  return Math.round((local - at.getTime()) / 60_000)
}

const dayKey = (at: Date, zone: string) => new Date(at.getTime() + zoneOffset(zone, at) * 60_000).toISOString().slice(0, 10)

/** That clock time on that local day, as an instant. */
function clock(day: string, hours: number, minutes: number, zone: string): Date {
  const guess = new Date(`${day}T${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}:00Z`)
  return new Date(guess.getTime() - zoneOffset(zone, guess) * 60_000)
}

function eachDay(start: Date, end: Date, zone: string): string[] {
  const days: string[] = []
  for (let at = start.getTime(); at <= end.getTime() + DAY; at += DAY) {
    const key = dayKey(new Date(at), zone)
    if (key <= dayKey(end, zone) && !days.includes(key)) days.push(key)
  }
  return days
}

const center = (osmId: string): Coordinate => recordedPlace(osmId)!.geometry.value.center

/** The recorded walk, streetcar and walk from home to the museum, as the day's commute. */
function commute() {
  const trip = recordedTrips('transit').trips.find(({ trip: { segments } }) =>
    segments.map((segment) => segment.mode).join() === 'walking,transit,walking' && segments[1].details?.transitDetails?.route?.type === 'tram',
  )!.trip
  return trip.segments
}

const iso = (d: Date) => d.toISOString()

/** The entry builders for one local day, with ids keyed to it. */
function entries(key: string, zone: string) {
  return {
    at: (h: number, m: number) => clock(key, h, m, zone),
    stop: (id: string, name: string, from: Date, to: Date, coordinate: Coordinate): LocationHistoryEntry => ({
      type: 'stop', id: `${key}-${id}`, name, address: null, coordinate, startTime: iso(from), endTime: iso(to), duration: (to.getTime() - from.getTime()) / 1000,
    }),
    move: (id: string, mode: TravelMode, from: Date, to: Date, distance: number, geometry: Coordinate[], extra?: Partial<LocationHistorySegment>): LocationHistoryEntry => ({
      type: 'segment', id: `${key}-${id}`, mode, startTime: iso(from), endTime: iso(to), duration: (to.getTime() - from.getTime()) / 1000, distance, geometry, ...extra,
    }),
  }
}

function weekday(key: string, zone: string): LocationHistoryEntry[] {
  const { at, stop, move } = entries(key, zone)

  const [walkIn, ride, walkOut] = commute()
  const details = ride.details!.transitDetails!
  const rideFrom = at(8, 52)
  const rideTo = new Date(rideFrom.getTime() + ride.duration * 1000)
  const leg: LocationHistoryTransitLeg = {
    line: { name: details.route.shortName ?? details.route.longName ?? '', color: details.route.color ?? null, textColor: details.route.textColor ?? null, routeType: details.route.type },
    from: { name: details.departureStop.name, coordinate: details.departureStop.location },
    to: { name: details.arrivalStop.name, coordinate: details.arrivalStop.location },
    startTime: iso(rideFrom),
    endTime: iso(rideTo),
    geometry: ride.geometry,
  }
  const museum = center(DISCOVERY_PLACE)
  const hall = center(OPTIMIST_HALL)
  const bakery = center(AMELIES)
  const drive = recordedTrips('driving').trips[0].trip.segments[0]

  return [
    stop('home-am', 'Home', at(7, 0), at(8, 5), HOME),
    move('walk-bakery', TravelMode.WALKING, at(8, 5), at(8, 10), 380, [HOME, bakery]),
    stop('bakery', 'Amelie’s French Bakery and Cafe', at(8, 10), at(8, 40), bakery),
    move('walk-in', TravelMode.WALKING, at(8, 40), at(8, 52), walkIn.distance, walkIn.geometry),
    move('ride', TravelMode.TRANSIT, rideFrom, rideTo, ride.distance, ride.geometry, { transitLegs: [leg] }),
    move('walk-out', TravelMode.WALKING, rideTo, at(9, 22), walkOut.distance, walkOut.geometry),
    stop('museum', 'Discovery Place Science', at(9, 22), at(12, 30), museum),
    move('bike', TravelMode.CYCLING, at(12, 34), at(12, 49), 3300, [museum, { lat: 35.2335, lng: -80.8338 }, { lat: 35.2382, lng: -80.8237 }, hall]),
    stop('hall', 'Optimist Hall', at(12, 49), at(14, 10), hall),
    move('drive', TravelMode.DRIVING, at(17, 30), at(17, 30 + Math.round(drive.duration / 60)), drive.distance, [...(drive.geometry)].reverse()),
    stop('home-pm', 'Home', at(17, 30 + Math.round(drive.duration / 60)), at(23, 0), HOME),
  ]
}

/** Stations along the Blue Line from NoDa to uptown. */
const BLUE_LINE = {
  from: { name: '36th Street Station', coordinate: { lat: 35.2433, lng: -80.8118 } },
  to: { name: '7th Street Station', coordinate: { lat: 35.2268, lng: -80.8385 } },
  shape: [
    { lat: 35.2433, lng: -80.8118 },
    { lat: 35.2353, lng: -80.8196 },
    { lat: 35.2293, lng: -80.8258 },
    { lat: 35.2285, lng: -80.8335 },
    { lat: 35.2268, lng: -80.8385 },
  ],
}

/** A subway ride uptown to the museum, then a ride home by bike. */
function sunday(key: string, zone: string): LocationHistoryEntry[] {
  const { at, stop, move } = entries(key, zone)
  const museum = center(DISCOVERY_PLACE)
  const leg: LocationHistoryTransitLeg = {
    line: { name: 'Blue', color: '0072CE', textColor: 'FFFFFF', routeType: 'subway' },
    from: BLUE_LINE.from,
    to: BLUE_LINE.to,
    startTime: iso(at(10, 57)),
    endTime: iso(at(11, 9)),
    geometry: BLUE_LINE.shape,
  }
  return [
    stop('home-am', 'Home', at(9, 0), at(10, 40), HOME),
    move('walk-station', TravelMode.WALKING, at(10, 40), at(10, 57), 1150, [HOME, BLUE_LINE.from.coordinate]),
    move('subway', TravelMode.TRANSIT, at(10, 57), at(11, 9), 3300, BLUE_LINE.shape, { transitLegs: [leg] }),
    move('walk-museum', TravelMode.WALKING, at(11, 9), at(11, 16), 420, [BLUE_LINE.to.coordinate, museum]),
    stop('museum', 'Discovery Place Science', at(11, 16), at(14, 30), museum),
    move('bike-home', TravelMode.CYCLING, at(14, 35), at(14, 58), 5100, [museum, { lat: 35.2382, lng: -80.8237 }, HOME]),
    stop('home-pm', 'Home', at(14, 58), at(23, 0), HOME),
  ]
}

const ROGERS_AVE = { lat: 40.6762, lng: -73.953 }
const LGA = { lat: 40.7772, lng: -73.8726 }
const CLT = { lat: 35.2151, lng: -80.9448 }

/** A night in Brooklyn next door to a church, named by its address, then a flight home from LaGuardia. */
function flightDay(key: string, zone: string): LocationHistoryEntry[] {
  const { at, stop, move } = entries(key, zone)
  const home = { ...stop('home-pm', 'Home', at(11, 5), at(23, 0), HOME), bookmarkId: 'bookmark-home' }
  return [
    { ...stop('rogers', '139 Rogers Avenue', at(0, 0), at(6, 30), ROGERS_AVE), address: { formatted: 'Brooklyn' } },
    move('drive-lga', TravelMode.DRIVING, at(6, 30), at(7, 20), 16_400, [ROGERS_AVE, { lat: 40.7347, lng: -73.9002 }, LGA]),
    move('flight', TravelMode.FLIGHT, at(8, 5), at(10, 15), 870_000, flightArc(LGA, CLT), {
      flight: { from: { name: 'LaGuardia Airport', code: 'LGA' }, to: { name: 'Charlotte Douglas International Airport', code: 'CLT' } },
    }),
    move('drive-home', TravelMode.DRIVING, at(10, 30), at(11, 5), 19_800, [CLT, { lat: 35.2271, lng: -80.8431 }, HOME]),
    home,
  ]
}

const weekdayOf = (key: string) => new Date(`${key}T12:00:00Z`).getUTCDay()

function day(key: string, zone: string): LocationHistoryEntry[] {
  if (weekdayOf(key) === 0) return sunday(key, zone)
  if (weekdayOf(key) === 6) return flightDay(key, zone)
  return weekday(key, zone)
}

function stats(start: Date, end: Date, zone: string): LocationHistoryDailyStats[] {
  return eachDay(start, end, zone).map((date, i) => {
    const weekend = [0, 6].includes(new Date(`${date}T12:00:00Z`).getUTCDay())
    const distance = (weekend ? 9000 : 4200) + ((i * 2654) % 5200)
    return { date, distance, duration: distance / 2 }
  })
}

/** Every weekday has the same outing, Saturday a flight home and Sunday a subway ride, so any range shows a full timeline. */
export function locationHistory(query: URLSearchParams): LocationHistory {
  const zone = query.get('timezone') || 'America/New_York'
  const start = new Date(query.get('start') ?? Date.now() - DAY)
  const end = new Date(query.get('end') ?? Date.now())
  const now = Date.now()
  const entries = eachDay(start, end, zone)
    .flatMap((key) => day(key, zone))
    .filter((entry) => Date.parse(entry.startTime) < now && Date.parse(entry.endTime) > start.getTime() && Date.parse(entry.startTime) < end.getTime())
  const statsStart = new Date(query.get('statsStart') ?? start)
  const statsEnd = new Date(query.get('statsEnd') ?? end)
  return { range: { start: start.toISOString(), end: end.toISOString() }, entries, dailyStats: stats(statsStart, statsEnd, zone), source: SOURCE }
}

export function placeVisits(): PlaceVisitHistory {
  const recent = [3, 10, 10.2, 24, 41].map((daysAgo, i) => {
    const start = Date.now() - daysAgo * DAY
    const duration = [2400, 1800, 50, 3900, 5200][i]
    return { id: `v${i}`, startTime: new Date(start).toISOString(), endTime: new Date(start + duration * 1000).toISOString(), duration }
  })
  return {
    totalVisits: 12,
    lastVisit: recent[0].startTime,
    firstVisit: new Date(Date.now() - 280 * DAY).toISOString(),
    totalDuration: 6.4 * 3600,
    recentVisits: recent,
    source: SOURCE,
  }
}
