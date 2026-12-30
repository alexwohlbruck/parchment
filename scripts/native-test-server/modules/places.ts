import { get, PASS, post, type Context, type Route } from '../router'
import { findRecordedPlace, recordedCategorySearch, recordedRelated, recordedSearch, recordedTrips } from '../fixtures/places'
import { placeFields, type PlaceFieldSet } from '../../../server/src/lib/place/watch-fields'
import { computeUpstream, postUpstream, proxy } from '../upstream'
import { trailsCategory, withElevation } from '../watch-outdoors'
import { convertToAutocompleteResult } from '../../../server/src/lib/search/search-result'
import type { SearchResult } from '../../../server/src/types/search.types'
import { alongRouteCategories } from '../../../server/src/services/directions/along-route-categories.service'

const isTimeZone = (parent: { name?: string }) => /\btime ?zone\b/i.test(parent.name ?? '')

/** "Located in" from production, minus the time-zone areas OSM files places under. */
async function relatedPlaces(ctx: Context) {
  const osmId = ctx.query.get('osmId') ?? ''
  const recorded = recordedRelated(osmId, ctx.query.get('strategy') ?? '')
  if (recorded) return recorded
  const res = await proxy(ctx.req, ctx.url)
  if (!res.ok) return res
  const data = await res.json()
  const value = data?.data?.value
  if (Array.isArray(value?.parents)) value.parents = value.parents.filter((parent: { name?: string }) => !isTimeZone(parent))
  return data
}

/** A recorded place by id or by name, else production's; either trimmed to the field set asked for, as the server does. */
async function details(ctx: Context) {
  const { query } = ctx
  const fields = (query.get('fields') ?? undefined) as PlaceFieldSet | undefined
  const source = query.get('source')
  const id = query.get('id')
  const recorded = findRecordedPlace({ id: source && id ? `${source}/${id}` : null, name: query.get('name') })
  if (recorded) return placeFields(recorded, fields)
  const res = await proxy(ctx.req, ctx.url)
  return res.ok && fields ? placeFields(await res.json(), fields) : res
}

/** Recorded places of the preset, else production's, so every category the apps offer finds something. */
function categorySearch(body: Parameters<typeof recordedCategorySearch>[0]) {
  const recorded = recordedCategorySearch(body)
  return recorded.results.length || body.offset ? recorded : postUpstream('/search/category', body)
}

/** The recorded search, slimmed to the autocomplete shape when asked, as the server does. */
function search({ query }: Context) {
  const recorded = recordedSearch(query.get('q') ?? '') as { results: SearchResult[] } | null
  if (!recorded) return PASS
  if (query.get('autocomplete') !== 'true') return recorded
  return { ...recorded, results: recorded.results.map(convertToAutocompleteResult) }
}

async function estimates(ctx: Context) {
  const points: Point[] = ctx.body?.waypoints ?? []
  if (points.length >= 2 && !plansRecordedEnds(recordedTrips('driving'), points)) {
    const live = await computeUpstream('/directions/estimates', ctx.body)
    if (live) return live
  }
  const seconds: Record<string, number> = {}
  for (const mode of (ctx.body?.modes ?? []) as string[]) {
    const recordedMode = mode === 'cycling' ? 'biking' : mode
    seconds[mode] = recordedTrips(recordedMode).trips[0]?.trip.tripStats.totalDuration ?? 900
  }
  return { estimates: seconds }
}

type Point = { lat: number; lng: number }

const EARTH_M = 6_371_000

function metresBetween(a: Point, b: Point) {
  const rad = Math.PI / 180
  const x = (b.lng - a.lng) * rad * Math.cos(((a.lat + b.lat) / 2) * rad)
  const y = (b.lat - a.lat) * rad
  return Math.hypot(x, y) * EARTH_M
}

/** A reroute straight back to the segment's end, so a watch or phone walking off the route sees a fresh one at once. */
function reroute({ body }: Context) {
  const from: Point = body?.position
  const to: Point = body?.destination
  const mode = body?.mode === 'cycling' || body?.mode === 'driving' ? body.mode : 'walking'
  const distance = metresBetween(from, to)
  const steps = Math.max(1, Math.round(distance / 20))
  const geometry = Array.from({ length: steps + 1 }, (_, i) => ({ lat: from.lat + ((to.lat - from.lat) * i) / steps, lng: from.lng + ((to.lng - from.lng) * i) / steps }))
  const duration = distance / (mode === 'walking' ? 1.4 : mode === 'cycling' ? 5 : 12)
  return {
    segment: {
      mode,
      geometry,
      duration,
      distance,
      instructions: [
        { type: 'start', text: 'Head back to the route', coordinate: from, distance, duration },
        { type: 'destination', text: 'Arrive', coordinate: to, distance: 0, duration: 0 },
      ],
    },
  }
}

/** The plans last served, by mode: a ride's departure boards keep to the times its plan gave the app. */
const served = new Map<string, ReturnType<typeof recordedTrips>>()

/** Within this of the recording's ends, a request gets the recorded plan; elsewhere, production's. */
const RECORDED_ENDS_M = 300

function plansRecordedEnds(plan: ReturnType<typeof recordedTrips>, points: Point[]) {
  const segments = plan.trips[0]?.trip.segments as { geometry?: Point[] }[] | undefined
  const start = segments?.[0]?.geometry?.[0]
  const end = segments?.at(-1)?.geometry?.at(-1)
  if (!start || !end || points.length !== 2) return false
  return metresBetween(points[0], start) < RECORDED_ENDS_M && metresBetween(points[1], end) < RECORDED_ENDS_M
}

async function directions({ body }: Context) {
  const mode = body?.selectedMode ?? 'multi'
  const recorded = recordedTrips(mode)
  const waypoints = body?.waypoints ?? []
  const points = waypoints.map((waypoint: { location: Point }) => waypoint.location)
  const live = points.length >= 2 && !plansRecordedEnds(recorded, points) ? await computeUpstream('/directions', body) : null
  const plan = live ?? recorded
  served.set(mode, plan)
  return withElevation(plan, body)
}

/** How late the booked run is running, live. */
const LIVE_DELAY_S = 120
/** Other runs of the line, timetabled only, minutes from the booked one. */
const OTHER_RUNS_MIN = [-15, 15, 30]

type RideStop = { id: string; name: string; location: Point; departureTime?: string; arrivalTime?: string }

function run(details: any, stop: RideStop, minutes: number) {
  const scheduled = Date.parse((stop.departureTime ?? stop.arrivalTime)!) + minutes * 60_000
  const live = minutes === 0
  return {
    tripId: live ? details.trip?.id : `${details.trip?.id}-${minutes}`,
    route: details.route,
    headsign: details.headsign,
    directionId: details.directionId,
    departureTime: new Date(scheduled + (live ? LIVE_DELAY_S * 1000 : 0)).toISOString(),
    scheduledDepartureTime: new Date(scheduled).toISOString(),
    realTime: live,
    cancelled: false,
    delay: live ? LIVE_DELAY_S : null,
  }
}

/** Departure boards at the stops of the rides last planned: the booked run live and 2 minutes late, others timetabled. */
function rideDepartures({ query }: Context) {
  const at = { lat: Number(query.get('lat')), lng: Number(query.get('lng')) }
  const radius = Number(query.get('radius') ?? 50)
  const boards = new Map<string, { stop: object; departures: object[] }>()
  for (const plan of served.values()) {
    for (const { trip } of plan.trips) {
      for (const segment of trip.segments as any[]) {
        if (segment.mode !== 'transit') continue
        const details = segment.details?.transitDetails ?? segment.details
        for (const stop of (details?.stops ?? []) as RideStop[]) {
          const distance = metresBetween(at, stop.location)
          if (distance > radius) continue
          const board = boards.get(stop.id) ?? { stop: { id: stop.id, name: stop.name, ...stop.location, distance }, departures: [] }
          board.departures.push(...[0, ...OTHER_RUNS_MIN].map((minutes) => run(details, stop, minutes)))
          boards.set(stop.id, board)
        }
      }
    }
  }
  return boards.size ? [...boards.values()] : PASS
}

export const routes: Route[] = [
  get('/places/details', details),
  get('/places/widgets/related_places', relatedPlaces),
  get('/search/along-route/categories', () => alongRouteCategories('en-US')),
  get('/search', search),
  post('/search/category', ({ body }) => trailsCategory(body) ?? categorySearch(body)),
  post('/directions', directions),
  post('/directions/estimates', estimates),
  post('/directions/reroute', reroute),
  post('/directions/alternatives', ({ body }) => postUpstream('/directions/alternatives', body)),
  post('/directions/snapshots', () => ({ id: crypto.randomUUID().slice(0, 10) })),
  get('/transit/departures', rideDepartures),
]
