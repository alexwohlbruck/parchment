/** What the trip planning and isochrone routes send, for the API reference. Documentation only: nothing validates against it. */

import { t } from 'elysia'
import { jsonObject } from '../../types/api-response.types'
import { ISOCHRONE_MODES } from '../../types/isochrone.types'
import { INSTRUCTION_MODIFIERS, INSTRUCTION_TYPES, SURFACE_CATEGORIES } from '../../types/unified-routing.types'
import { literals, nullable, timestamp } from '../api-docs.schemas'

const loose = { additionalProperties: true }
const stringEnum = <const V extends readonly string[]>(values: V) =>
  t.Unsafe<V[number]>({ type: 'string', enum: [...values] })

const coordinateSchema = t.Object({
  lng: t.Number(),
  lat: t.Number(),
  elevation: t.Optional(t.Number({ description: 'Metres above sea level.' })),
})

const instructionSchema = t.Object({
  type: stringEnum(INSTRUCTION_TYPES),
  modifier: t.Optional(stringEnum(INSTRUCTION_MODIFIERS)),
  text: t.String(),
  coordinate: coordinateSchema,
  distance: t.Number({ description: 'Metres to the next instruction.' }),
  duration: t.Number({ description: 'Seconds to the next instruction.' }),
  streetName: t.Optional(t.String()),
  exitNumber: t.Optional(t.Number({ description: 'Roundabout exit.' })),
  exitRef: t.Optional(t.String({ description: "A motorway exit's posted number." })),
  destination: t.Optional(t.String({ description: 'Where the signs at the maneuver point.' })),
}, loose)

const edgeSegmentSchema = t.Object({
  startDistance: t.Number({ description: 'Metres from the segment start.' }),
  endDistance: t.Number({ description: 'Metres from the segment start.' }),
  surface: t.Optional(stringEnum(SURFACE_CATEGORIES)),
  roadClass: t.Optional(t.String()),
}, loose)

const structureSchema = t.Object({
  startDistance: t.Number({ description: 'Metres from the segment start.' }),
  endDistance: t.Number({ description: 'Metres from the segment start.' }),
  kind: literals(['bridge', 'tunnel', 'covered', 'ground']),
  layer: t.Optional(t.Number()),
  ways: t.Array(t.Number(), { description: 'OSM way ids.' }),
  deck: t.Optional(t.String()),
  source: t.Optional(literals(['surveyed', 'mapped', 'estimated'])),
  profile: t.Optional(t.Array(t.Array(nullable(t.Number())), {
    description: '`[metres along, metres above sea level, metres above ground]`, null where not known. Absent where the height is not known.',
  })),
}, loose)

const hazardSchema = t.Object({
  kind: t.String(),
  severity: literals(['low', 'medium', 'high']),
  startDistance: t.Number(),
  endDistance: t.Optional(t.Number({ description: 'Present for stretches; absent for points.' })),
  coordinate: coordinateSchema,
}, loose)

const streetRouteFields = {
  duration: t.Number({ description: 'Seconds.' }),
  distance: t.Number({ description: 'Metres.' }),
  instructions: t.Array(instructionSchema),
  edgeSegments: t.Optional(t.Array(edgeSegmentSchema)),
  structures: t.Optional(t.Array(structureSchema, { description: 'Bridges, tunnels and covered ways along the segment. Absent where not looked up.' })),
  hazards: t.Optional(t.Array(hazardSchema)),
  drivingSide: t.Optional(literals(['right', 'left'])),
  laneGeometry: t.Optional(t.Object({
    dividerCoordinates: t.Optional(t.Array(t.Tuple([t.Number(), t.Number()]))),
    coordinates: t.Array(t.Tuple([t.Number(), t.Number()])),
    measures: t.Array(t.Number(), { description: 'Distance along `geometry` each coordinate stands for.' }),
  })),
  lanePlan: t.Optional(t.Array(t.Object({ instruction: t.Number() }, loose))),
}

const tripWaypointSchema = t.Object({
  location: coordinateSchema,
  type: literals(['origin', 'destination', 'via']),
  address: t.Optional(t.String()),
  label: t.Optional(t.String()),
}, loose)

const tripSegmentSchema = t.Object({
  segmentIndex: t.Number(),
  legIndex: t.Optional(t.Number({ description: 'Which hop between waypoints the segment belongs to.' })),
  mode: literals(['walking', 'driving', 'biking', 'transit', 'rideshare', 'paratransit', 'mixed']),
  start: tripWaypointSchema,
  end: tripWaypointSchema,
  startTime: timestamp(),
  endTime: timestamp(),
  waitSeconds: t.Optional(t.Number()),
  geometry: t.Unknown({ description: 'GeoJSON or an encoded polyline.' }),
  details: t.Optional(t.Object({}, { ...loose, description: '`transitDetails`, `vehicleDetails` or `sharedMobilityDetails`.' })),
  streetTransfer: t.Optional(t.Boolean()),
  ...streetRouteFields,
}, loose)

const currencySchema = t.Object({ value: t.Number(), currency: t.String() })

const tripStatsSchema = t.Object({
  totalDuration: t.Number({ description: 'Seconds.' }),
  totalDistance: t.Number({ description: 'Metres.' }),
  totalCost: t.Optional(currencySchema),
  totalCo2: t.Optional(t.Number({ description: 'Grams.' })),
  totalWalkingDistance: t.Optional(t.Number({ description: 'Metres.' })),
  totalTransfers: t.Optional(t.Number()),
})

export const tripSchema = t.Object({
  segments: t.Array(tripSegmentSchema),
  tripStats: tripStatsSchema,
  earliestStartTime: timestamp(),
  latestEndTime: timestamp(),
  departureProfile: t.Optional(t.Object({
    runs: t.Array(t.Object({ leaveBy: timestamp(), departAt: timestamp(), arriveAt: timestamp(), live: t.Boolean() }, loose)),
    plannedRunIndex: t.Number(),
    validUntil: timestamp('Leave times after this are outside the boards read.'),
  })),
  vehicleInHand: t.Optional(nullable(t.Object({
    mode: literals(['driving', 'biking']),
    vehicle: t.Optional(t.Object({}, loose)),
  }, { ...loose, description: 'Two-waypoint plans: the car or bike the rider still has on arrival, or null. Send it back as `heldVehicle` to plan the next hop.' }))),
  generatedAt: timestamp(),
}, loose)

export const tripPlanResponseSchema = t.Object({
  request: t.Object({}, { ...loose, description: 'The request as planned.' }),
  trips: t.Array(t.Object({
    trip: tripSchema,
    score: t.Object({ overall: t.Number({ description: '0 to 1, higher is better.' }) }, loose),
    rank: t.Number(),
    elevationProfile: t.Optional(t.Object({
      distances: t.Array(t.Number(), { description: 'Metres along the trip, at most 200.' }),
      elevations: t.Array(t.Number(), { description: 'Metres above sea level at each distance.' }),
      ascent: t.Number({ description: 'Metres climbed, not counting driving.' }),
      descent: t.Number({ description: 'Metres descended, not counting driving.' }),
    }, { description: 'Only with `elevation: true`, and only when the trip carries heights.' })),
  })),
  metadata: t.Object({
    totalCandidatesGenerated: t.Number(),
    processingTime: t.Number({ description: 'Milliseconds.' }),
    warnings: t.Optional(t.Array(t.String())),
  }, loose),
})

const rerouteSegmentSchema = t.Object({
  mode: literals(['walking', 'cycling', 'driving']),
  geometry: t.Array(coordinateSchema),
  ...streetRouteFields,
})

export const rerouteResponseSchema = t.Object({ segment: rerouteSegmentSchema })

export const alternativesResponseSchema = t.Object({
  alternatives: t.Array(t.Composite([
    rerouteSegmentSchema,
    t.Object({
      metrics: t.Object({
        duration: t.Number(),
        distance: t.Number(),
        turns: t.Number(),
        protectedShare: t.Number({ description: 'Share of distance separated from traffic, 0 to 1.' }),
        majorRoadShare: t.Number({ description: 'Share of distance on major roads, 0 to 1.' }),
        crossings: t.Number(),
        via: nullable(t.String({ description: 'The street carrying most of the route.' })),
      }),
    }),
  ])),
})

export const snapshotCreatedSchema = t.Object({
  id: t.String({ description: 'The capability token addressing the snapshot.' }),
  expiresAt: timestamp(),
})

export const snapshotSchema = t.Object({
  id: t.String(),
  request: jsonObject('The trip request the trip was planned from.'),
  trip: jsonObject('The chosen trip, as `POST /directions` returned it.'),
  createdAt: timestamp(),
  expiresAt: timestamp(),
})

export const isochroneModesSchema = t.Object({
  modes: t.Array(t.Object({
    mode: literals(ISOCHRONE_MODES),
    engine: t.String(),
    maxDurationSeconds: t.Number(),
    aliases: t.Array(t.String()),
  })),
  maxContours: t.Number(),
})

const isochroneGeometry = t.Union([
  t.Object({ type: t.Literal('Polygon'), coordinates: t.Array(t.Array(t.Array(t.Number()))) }),
  t.Object({ type: t.Literal('MultiPolygon'), coordinates: t.Array(t.Array(t.Array(t.Array(t.Number())))) }),
])

export const isochroneSchema = t.Object({
  mode: literals(ISOCHRONE_MODES),
  origin: t.Object({ lat: t.Number(), lng: t.Number() }),
  arriveBy: t.Boolean(),
  time: t.Optional(t.String({ description: 'Resolved query time, transit only.' })),
  isochrones: t.Object({
    type: t.Literal('FeatureCollection'),
    features: t.Array(t.Object({
      type: t.Literal('Feature'),
      properties: t.Object({
        mode: literals(ISOCHRONE_MODES),
        durationSeconds: t.Number(),
        durationMinutes: t.Number(),
        bucket: t.Number({ description: '0 is the innermost contour.' }),
        stops: t.Optional(t.Number()),
      }),
      geometry: nullable(isochroneGeometry),
    })),
  }),
  meta: t.Object({ durations: t.Array(t.Number()), computeMs: t.Number() }, loose),
})

export { jsonResponse } from '../../types/api-response.types'
