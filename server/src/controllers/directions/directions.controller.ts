import { Elysia, t } from 'elysia'
import { makeClientRateLimit, tieredRateLimitHandler } from '../../middleware/rate-limit.middleware'
import { CoordinateSchema, RoutingPreferencesSchema, TripModeTokenSchema, VehicleSchema } from '../../types/directions-api.types'
import { randomBytes } from 'node:crypto'
import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { plannedTrips } from '../../schema/planned-trips.schema'
import { hasPremiumNavigation, planTripFor } from '../../services/directions/planned-trip.service'
import { alternativeSegments, rerouteSegment } from '../../services/directions/reroute.service'
import { attachHazards } from '../../services/directions/route-hazards.service'
import { attachLanes } from '../../services/directions/route-lanes.service'
import { estimateModes } from '../../services/directions/mode-estimates.service'
import { ESTIMATE_MODES } from '../../lib/directions/mode-estimates'
import { optionalAuth } from '../../middleware/auth.middleware'
import {
  TripRequest,
  VehicleType,
  WaypointType,
  EnergyType,
  SORT_PREFERENCES,
} from '../../types/trip.types'
import { logError } from '../../lib/logger'
import { i18nPlugin } from '../../middleware/i18n.middleware'

// Validation schemas for multimodal trip planning

const RerouteBodySchema = t.Object({
  position: CoordinateSchema,
  heading: t.Optional(t.Number({ minimum: 0, maximum: 360 })),
  speed: t.Optional(t.Number({ minimum: 0, description: 'Metres per second. Walking, and cycling below 4 m/s, ignore `heading`: they can turn round.' })),
  destination: CoordinateSchema,
  mode: t.Union([t.Literal('walking'), t.Literal('cycling'), t.Literal('driving')]),
  routingPreferences: t.Optional(t.Record(t.String(), t.Any())),
})

const WaypointSchema = t.Object({
  location: CoordinateSchema,
  address: t.Optional(t.String({ description: 'The address line, e.g. "139 Rogers Avenue". The route ends on that street when it runs near the location.' })),
  label: t.Optional(t.String()),
  type: t.Union([
    t.Literal('origin'),
    t.Literal('destination'),
    t.Literal('via'),
  ]),
  // Per-waypoint time constraints
  departAfter: t.Optional(t.String({ format: 'date-time' })),
  arriveBy: t.Optional(t.String({ format: 'date-time' })),
  dwellTime: t.Optional(t.Number({ minimum: 0 })),
  heading: t.Optional(t.Number({
    minimum: 0,
    maximum: 360,
    description: 'Origin only, when it is the device location: the compass heading in degrees the traveller faces or moves.',
  })),
  speed: t.Optional(t.Number({ minimum: 0, description: 'Origin only: the device speed in m/s.' })),
})


const AccessPointSchema = t.Object({
  osmId: t.String(),
  code: t.Optional(t.String()),
  name: t.Optional(t.String()),
  location: t.Optional(CoordinateSchema),
})


// Schema for SelectedMode type
const SelectedModeSchema = t.Union([
  t.Literal('multi'),
  t.Literal('walking'),
  t.Literal('driving'),
  t.Literal('biking'),
  t.Literal('transit'),
  t.Literal('rideshare'),
] as const)

const SortPreferenceSchema = t.UnionEnum(SORT_PREFERENCES)

const TripRequestSchema = t.Object({
  waypoints: t.Array(WaypointSchema, { minItems: 2 }),
  selectedMode: t.Optional(SelectedModeSchema),
  sortPreference: t.Optional(SortPreferenceSchema),
  excludedModes: t.Optional(t.Array(TripModeTokenSchema, {
    uniqueItems: true,
    description:
      'Modes the rider does not use. Trips with a segment in any of them are left out, '
      + 'except the mode of the selected tab, which is always planned. `driving` covers '
      + 'park-and-ride, `biking` an owned bike (bike-to-station, carry-on), `bikeshare` '
      + 'shared bikes and scooters, `transit` any trip with a transit leg.',
  })),
  routingPreferences: t.Optional(RoutingPreferencesSchema),
  availableVehicles: t.Optional(t.Array(VehicleSchema)),
  knownAccessPoints: t.Optional(t.Array(AccessPointSchema)),
  preferredDepartureTime: t.Optional(t.String()),
  preferredArrivalTime: t.Optional(t.String()),
  requestId: t.Optional(t.String()),
  timestamp: t.Optional(t.String()),
})

const EstimateModeSchema = t.UnionEnum(ESTIMATE_MODES)

const ModeEstimatesSchema = t.Object({
  waypoints: t.Array(CoordinateSchema, { minItems: 2, maxItems: 25 }),
  modes: t.Array(EstimateModeSchema, { minItems: 1, uniqueItems: true }),
  routingPreferences: t.Optional(t.Object(
    Object.fromEntries(ESTIMATE_MODES.map(mode => [mode, t.Optional(RoutingPreferencesSchema)])),
    { description: 'Preferences per mode, as the trip plan for that mode would send them.' },
  )),
  departureTime: t.Optional(t.String({ format: 'date-time', description: 'Leave at this time; omit to leave now.' })),
})

const app = new Elysia({ prefix: '/directions' })
  .use(i18nPlugin)
  .use(optionalAuth)
  .use(makeClientRateLimit({ name: 'directions', limit: 60 }))

/**
 * Plan a multimodal trip (replaces original directions endpoint)
 * POST /directions/
 */
app.post(
  '/',
  async (ctx) => {
    const { body, language, user } = ctx
    try {
      const request: TripRequest = {
        language,
        waypoints: body.waypoints.map((wp) => ({
          location: {
            lat: wp.location.lat,
            lng: wp.location.lng,
          },
          address: wp.address,
          label: wp.label,
          type: wp.type as WaypointType,
          departAfter: wp.departAfter,
          arriveBy: wp.arriveBy,
          dwellTime: wp.dwellTime,
          heading: wp.heading,
          speed: wp.speed,
        })),
        selectedMode: body.selectedMode,
        sortPreference: body.sortPreference,
        excludedModes: body.excludedModes,
        routingPreferences: body.routingPreferences,
        availableVehicles: body.availableVehicles?.map((vehicle) => ({
          id: vehicle.id,
          type: vehicle.type as VehicleType,
          energyType: vehicle.energyType as EnergyType,
          name: vehicle.name,
          location: vehicle.location
            ? {
                lat: vehicle.location.lat,
                lng: vehicle.location.lng,
              }
            : undefined,
        })),
        knownAccessPoints: body.knownAccessPoints,
        preferredDepartureTime: body.preferredDepartureTime,
        preferredArrivalTime: body.preferredArrivalTime,
        requestId:
          body.requestId ||
          `trip-${Date.now()}-${Math.random().toString(36).substr(2, 9)}`,
        timestamp: body.timestamp || new Date().toISOString(),
      }

      // Validate departure/arrival times
      if (request.preferredDepartureTime && request.preferredArrivalTime) {
        const depTime = new Date(request.preferredDepartureTime)
        const arrTime = new Date(request.preferredArrivalTime)

        if (depTime >= arrTime) {
          throw new Error('Departure time must be before arrival time')
        }
      }

      return await planTripFor(request, user?.id)
    } catch (error) {
      logError('Multimodal trip planning error', error)
      throw new Error(
        `Failed to plan trip: ${
          error instanceof Error ? error.message : 'Unknown error'
        }`,
      )
    }
  },
  {
    body: TripRequestSchema,
    detail: {
      summary: 'Plan a multimodal trip',
      description:
        'Generate multiple trip options using different transportation modes and combinations. '
        + 'A request with more than two waypoints returns one whole journey per travel '
        + 'strategy, each carried from stop to stop — a journey that cycles to the first stop '
        + 'still has the bike at the second. Segments carry `legIndex` to say which hop they '
        + 'belong to. A transit leg\'s `routeOptions` lists the other lines running the same '
        + 'stops at that time. Its `shortName` names the line; a line with no GTFS short name '
        + 'reads by its long name, and the train number moves to `trip.shortName`. A walking '
        + 'segment with `streetTransfer` leaves the paid area '
        + 'between stations the agency does not connect, so the next ride is a new fare. '
        + 'Where the station graph knows the station, a transit leg\'s `transitDetails` carry '
        + '`transfer` (how the change from the previous ride is made: its class, time and the walk), '
        + '`entrance` and `exit` (the entrance used for the first ride and the exit after the last, '
        + 'with the walk inside the station) and `boardingPosition` (where to stand on the train). '
        + 'A station walk that is not an `estimate` carries `geometry`, a level per vertex and written `steps`. '
        + 'Street instructions carry `exitNumber` for roundabouts and, where the map signposts '
        + 'the maneuver, `exitRef` (a motorway exit\'s number) and `destination` (where the signs point). '
        + 'Street segments carry `hazards`: crosswalks, traffic lights, stop and give-way signs, '
        + 'rail and tram crossings, tunnels, fords, steep grades, stairs, sharp curves, low '
        + 'clearances, school zones, where a bike lane ends or starts partway along a road, and '
        + 'the like, placed by distance along the segment. Some '
        + 'depend on conditions: unlit paths after sunset, flood-prone roads when rain is '
        + 'forecast, bridges at 2 °C or below, and speed cameras only where warning of them is '
        + 'lawful. Comfort hazards (rough surfaces, dismount sections, ferries, tolls, traffic '
        + 'calming, movable bridges, speed cameras, bike lanes starting) appear only for users with premium navigation. Driving and cycling segments carry `drivingSide`, and where the '
        + 'routing engine knows the lanes, `laneGeometry`: the route drawn in the lanes it takes (for '
        + 'cycling, the bike lane, or beside the traffic), with `measures` giving the distance along '
        + '`geometry` each coordinate stands for. Driving segments also carry `lanePlan`: per '
        + 'instruction index, the approach lanes left to right and which lead on. An origin with '
        + '`heading` starts driving routes, and cycling routes above 4 m/s `speed`, in that '
        + 'direction; walking routes ignore it. A trip with transit legs may carry '
        + '`departureProfile`: for each catchable run of its first transit leg, when to leave, '
        + 'when it arrives through the connections on the stop boards, and the tightest '
        + 'transfer. Runs stop where the boards end; `validUntil` is the last leave time covered.',
      tags: ['Trip Planning'],
    },
  },
)

app.post(
  '/estimates',
  async ({ body, language, user, status, t: translate }) => {
    if (!(await hasPremiumNavigation(user?.id))) {
      return status(403, { message: translate('errors.auth.forbidden') })
    }
    return {
      estimates: await estimateModes({
        waypoints: body.waypoints,
        modes: body.modes,
        routingPreferences: body.routingPreferences,
        departureTime: body.departureTime,
        language,
      }),
    }
  },
  {
    body: ModeEstimatesSchema,
    response: {
      200: t.Object({
        estimates: t.Object(Object.fromEntries(ESTIMATE_MODES.map(mode => [mode, t.Optional(t.Nullable(t.Number()))]))),
      }),
      403: t.Object({ message: t.String() }),
    },
    detail: {
      summary: 'Estimate travel time per mode',
      description:
        'Rough door-to-door seconds for each requested mode between the waypoints, in order, '
        + 'without planning full trips: no geometry, alternatives or vehicle pickups. A mode comes back '
        + '`null` when it has no route, or is out of reach (a walk over 100 km, a ride over 300 km). '
        + 'Transit is the earliest-arriving ride departing at `departureTime`, and is only estimated '
        + 'between two waypoints. Results are cached briefly. Requires premium navigation.',
      tags: ['Trip Planning'],
    },
  },
)

app.post(
  '/reroute',
  async ({ body, language, set, user }) => {
    try {
      const segment = await rerouteSegment({ ...body, language })
      if (!segment) {
        set.status = 404
        return { error: 'No route found' }
      }
      await Promise.all([attachHazards([segment], { premium: await hasPremiumNavigation(user?.id) }), attachLanes([segment])])
      return { segment }
    } catch (error) {
      logError('Reroute failed', error)
      set.status = 502
      return { error: error instanceof Error ? error.message : 'Reroute failed' }
    }
  },
  {
    body: RerouteBodySchema,
    detail: {
      summary: 'Reroute the current segment during navigation',
      description:
        'Plans a fresh street route from where the traveller is to the end of the segment '
        + 'they are on, favouring the direction they are already heading so the new route '
        + 'does not open with a U-turn. Send a position projected a few seconds ahead of the '
        + 'last fix. Returns one segment in the same shape as a `/directions` trip segment.',
      tags: ['Trip Planning'],
    },
  },
)

app.post(
  '/alternatives',
  async ({ body, language, set, user }) => {
    try {
      const alternatives = await alternativeSegments({ ...body, language })
      await Promise.all([attachHazards(alternatives, { premium: await hasPremiumNavigation(user?.id) }), attachLanes(alternatives)])
      return { alternatives }
    } catch (error) {
      logError('Route alternatives failed', error)
      set.status = 502
      return { error: error instanceof Error ? error.message : 'Route alternatives failed' }
    }
  },
  {
    body: RerouteBodySchema,
    detail: {
      summary: 'Alternative routes for the rest of the current segment',
      description:
        'The same request as `/reroute`, answered with up to three routes from where the traveller '
        + 'is to the end of their segment. Each is a segment like `/reroute` returns, plus `metrics`: '
        + '`duration`, `distance`, `turns`, `protectedShare` and `majorRoadShare` (fractions of '
        + 'distance), `crossings`, and `via`, the street carrying most of the route.',
      tags: ['Trip Planning'],
    },
  },
)


/**
 * Get available vehicle types
 * GET /directions/vehicle-types
 */
app.get(
  '/vehicle-types',
  async () => {
    return {
      vehicleTypes: [
        {
          type: 'car',
          name: 'Car',
          description: 'Personal automobile',
          supportedEnergyTypes: ['gas', 'electric', 'hybrid'],
        },
        {
          type: 'bike',
          name: 'Bicycle',
          description: 'Traditional bicycle',
          supportedEnergyTypes: [],
        },
        {
          type: 'e-bike',
          name: 'Electric Bike',
          description: 'Electric-assisted bicycle',
          supportedEnergyTypes: ['electric'],
        },
        {
          type: 'scooter',
          name: 'Scooter',
          description: 'Kick scooter',
          supportedEnergyTypes: [],
        },
        {
          type: 'e-scooter',
          name: 'Electric Scooter',
          description: 'Electric scooter',
          supportedEnergyTypes: ['electric'],
        },
        {
          type: 'moped',
          name: 'Moped',
          description: 'Small motorcycle',
          supportedEnergyTypes: ['gas', 'electric'],
        },
        {
          type: 'truck',
          name: 'Truck',
          description: 'Commercial vehicle',
          supportedEnergyTypes: ['gas', 'diesel', 'electric'],
        },
      ],
    }
  },
  {
    detail: {
      summary: 'Get available vehicle types',
      description: 'List all supported vehicle types and their characteristics',
      tags: ['Trip Planning'],
    },
  },
)

/**
 * Validate a trip request without planning
 * POST /directions/validate
 */
app.post(
  '/validate',
  async ({ body }) => {
    try {
      // Basic validation
      if (!body.waypoints || body.waypoints.length < 2) {
        return {
          valid: false,
          errors: ['At least 2 waypoints are required'],
        }
      }

      const errors: string[] = []
      const warnings: string[] = []

      // Validate waypoints
      for (let i = 0; i < body.waypoints.length; i++) {
        const wp = body.waypoints[i]
        if (
          !wp.location ||
          typeof wp.location.lat !== 'number' ||
          typeof wp.location.lng !== 'number'
        ) {
          errors.push(`Waypoint ${i + 1} must have valid coordinates`)
        }

        if (Math.abs(wp.location.lat) > 90) {
          errors.push(`Waypoint ${i + 1} latitude must be between -90 and 90`)
        }

        if (Math.abs(wp.location.lng) > 180) {
          errors.push(
            `Waypoint ${i + 1} longitude must be between -180 and 180`,
          )
        }
      }

      // Validate time constraints
      if (body.preferredDepartureTime && body.preferredArrivalTime) {
        const depTime = new Date(body.preferredDepartureTime)
        const arrTime = new Date(body.preferredArrivalTime)

        if (depTime >= arrTime) {
          errors.push('Departure time must be before arrival time')
        }

        const timeDiff = arrTime.getTime() - depTime.getTime()
        if (timeDiff < 60000) {
          // Less than 1 minute
          warnings.push('Very short time window between departure and arrival')
        }
      }

      // Validate vehicles
      if (body.availableVehicles) {
        for (let i = 0; i < body.availableVehicles.length; i++) {
          const vehicle = body.availableVehicles[i]
          if (!vehicle.id || !vehicle.type) {
            errors.push(`Vehicle ${i + 1} must have id and type`)
          }
        }
      }

      // Validate routing preferences
      if (body.routingPreferences) {
        const prefs = body.routingPreferences
        if (
          prefs.safetyVsSpeed !== undefined &&
          (prefs.safetyVsSpeed < 0 || prefs.safetyVsSpeed > 1)
        ) {
          errors.push('safetyVsSpeed must be between 0 and 1')
        }

        if (
          prefs.maxWalkingDistance !== undefined &&
          prefs.maxWalkingDistance < 0
        ) {
          errors.push('maxWalkingDistance must be non-negative')
        }

        if (prefs.maxTransfers !== undefined && prefs.maxTransfers < 0) {
          errors.push('maxTransfers must be non-negative')
        }
      }

      return {
        valid: errors.length === 0,
        errors: errors.length > 0 ? errors : undefined,
        warnings: warnings.length > 0 ? warnings : undefined,
      }
    } catch (error) {
      return {
        valid: false,
        errors: ['Invalid request format'],
      }
    }
  },
  {
    body: TripRequestSchema,
    detail: {
      summary: 'Validate trip request',
      description: 'Validate a trip request without actually planning the trip',
      tags: ['Trip Planning'],
    },
  },
)

/**
 * Get service status and capabilities
 * GET /directions/status
 */
app.get(
  '/status',
  async () => {
    return {
      status: 'operational',
      version: '1.0.0',
      capabilities: {
        supportedModes: [
          'walking',
          'driving',
          'biking',
          'transit',
          'rideshare',
          'paratransit',
          'mixed',
        ],
        supportedVehicleTypes: [
          'car',
          'bike',
          'scooter',
          'e-bike',
          'e-scooter',
          'moped',
          'truck',
        ],
        features: {
          multimodalPlanning: true,
          realtimeTransit: false, // TODO: Implement when GTFS-RT is added
          vehicleStateTracking: true,
          accessibilitySupport: true,
          costEstimation: true,
          co2Estimation: true,
          hazardDetection: false, // TODO: Implement hazard detection
        },
        limits: {
          maxWaypoints: 10,
          maxVehicles: 5,
          maxTripDuration: 86400, // 24 hours in seconds
          requestTimeout: 30000, // 30 seconds
        },
      },
      integrations: {
        transitData: [], // TODO: Add GTFS feeds
        rideshareProviders: [], // TODO: Add rideshare integrations
      },
      lastUpdated: new Date().toISOString(),
    }
  },
  {
    detail: {
      summary: 'Get service status and capabilities',
      description:
        'Get the current status and capabilities of the trip planning service',
      tags: ['Trip Planning'],
    },
  },
)

// A planned trip the user opened is saved as a snapshot addressed by a
// random capability token (the `pt` query param in trip URLs). Schedules
// and vehicle availability drift, so re-planning can't faithfully recreate
// a past trip — the snapshot makes refresh and cross-device shares
// deterministic. Unauthenticated by design: the unguessable token is the
// access control, like an unlisted link. Rows expire after 30 days.

const PLANNED_TRIP_TTL_MS = 30 * 24 * 3600 * 1000
const PLANNED_TRIP_MAX_BYTES = 384_000
const tripSnapshotLimit = tieredRateLimitHandler({
  name: 'trip-snapshots',
  signedIn: 30,
  anonymous: 10,
  windowMs: 60 * 60_000,
})

const SnapshotPointSchema = t.Object({ lat: t.Number(), lng: t.Number() }, { additionalProperties: true })

// The web client's TripOption, with segments as its TripSegmentView. Only the
// fields the trip view needs to render are checked; the rest pass through.
const SnapshotSegmentSchema = t.Object(
  {
    mode: t.String({ maxLength: 32 }),
    duration: t.Number(),
    distance: t.Optional(t.Number()),
    legIndex: t.Optional(t.Integer({ minimum: 0 })),
    startTime: t.Optional(t.String({ maxLength: 40 })),
    endTime: t.Optional(t.String({ maxLength: 40 })),
    geometry: t.Optional(t.Nullable(t.Array(SnapshotPointSchema, { maxItems: 20_000 }))),
    instructions: t.Optional(t.Array(t.Object({}, { additionalProperties: true }), { maxItems: 2_000 })),
  },
  { additionalProperties: true },
)

const TripSnapshotSchema = t.Object({
  request: t.Record(
    t.String({ maxLength: 16 }),
    t.Union([t.String({ maxLength: 2_048 }), t.Array(t.String({ maxLength: 2_048 }), { maxItems: 27 })]),
    { maxProperties: 12, description: 'The trip URL query: `wp`, `wpid`, `mode`, `sort`, `depart` and `sig`.' },
  ),
  trip: t.Object(
    {
      id: t.String({ minLength: 1, maxLength: 200 }),
      mode: t.String({ maxLength: 32 }),
      vehicleType: t.Optional(t.String({ maxLength: 32 })),
      vehicleId: t.Optional(t.String({ maxLength: 200 })),
      summary: t.Object(
        { totalDuration: t.Number(), totalDistance: t.Number() },
        { additionalProperties: true },
      ),
      segments: t.Array(SnapshotSegmentSchema, { minItems: 1, maxItems: 64 }),
      startTime: t.String({ maxLength: 40 }),
      endTime: t.String({ maxLength: 40 }),
      isRecommended: t.Optional(t.Boolean()),
      rank: t.Number(),
      provider: t.String({ maxLength: 64 }),
      cost: t.Optional(t.Object({}, { additionalProperties: true })),
      co2Emissions: t.Optional(t.Number()),
      departureProfile: t.Optional(t.Object({}, { additionalProperties: true })),
    },
    { description: 'The trip as the client rendered it.' },
  ),
})

app.post(
  '/trips',
  async ({ body, set, t, user }) => {
    if (JSON.stringify(body).length > PLANNED_TRIP_MAX_BYTES) {
      set.status = 413
      return { error: t('errors.trip.snapshotTooLarge') }
    }
    const id = randomBytes(8).toString('hex')
    const expiresAt = new Date(Date.now() + PLANNED_TRIP_TTL_MS)
    await db.insert(plannedTrips).values({
      id,
      userId: user?.id ?? null,
      request: body.request,
      trip: body.trip,
      expiresAt,
    })
    return { id, expiresAt: expiresAt.toISOString() }
  },
  {
    beforeHandle: tripSnapshotLimit,
    body: TripSnapshotSchema,
    detail: {
      summary: 'Persist a planned trip snapshot',
      description:
        'Saves the chosen trip and its planning inputs under a random ' +
        'capability token so trip URLs survive refresh and can be shared ' +
        'across devices. Snapshots expire after 30 days and are capped at ' +
        '384 KB. Each signed-in user can save 30 an hour; signed-out callers ' +
        '10 per IP.',
      tags: ['Trip Planning'],
    },
  },
)

app.get(
  '/trips/:id',
  async ({ params, set, t }) => {
    const rows = await db
      .select()
      .from(plannedTrips)
      .where(eq(plannedTrips.id, params.id))
      .limit(1)
    const row = rows[0]
    if (!row) {
      set.status = 404
      return { error: t('errors.trip.snapshotNotFound') }
    }
    if (row.expiresAt.getTime() < Date.now()) {
      await db.delete(plannedTrips).where(eq(plannedTrips.id, params.id))
      set.status = 404
      return { error: t('errors.trip.snapshotExpired') }
    }
    return {
      id: row.id,
      request: row.request,
      trip: row.trip,
      createdAt: row.createdAt.toISOString(),
      expiresAt: row.expiresAt.toISOString(),
    }
  },
  {
    detail: {
      summary: 'Fetch a persisted trip snapshot',
      description:
        'Returns the trip and planning inputs saved under this token, or ' +
        '404 when unknown or expired.',
      tags: ['Trip Planning'],
    },
  },
)

export default app
