import { Elysia, t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import { requireIntegrationCredentials } from '../../middleware/integration-credentials.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import type { TranslateFn } from '../../lib/i18n/i18n.types'
import {
  parseHistoryRange,
  parsePlaceVisitQuery,
  parseStatsRange,
} from '../../lib/location/location-history-query'
import {
  fetchLocationHistory,
  fetchPlaceVisitHistory,
  LocationHistoryFailed,
  LocationHistoryUnavailable,
} from '../../services/location/location-history.service'

const locationHistoryRouter = new Elysia({ prefix: '/location-history' }).use(i18nPlugin).use(
  permissions(PermissionId.LOCATION_SHARING),
)

function providerFailure(err: unknown, t: TranslateFn) {
  if (err instanceof LocationHistoryUnavailable) {
    return { code: 503 as const, message: t('errors.integration.unavailable') }
  }
  if (err instanceof LocationHistoryFailed) {
    return { code: 502 as const, message: t('errors.integration.failed') }
  }
  throw err
}

/**
 * The integration is `user-e2ee`: the client decrypts its config and sends the
 * upstream endpoint and token as `X-Integration-Endpoint` and `X-Integration-Token`
 * on each request. They are used in memory and scrubbed from request logs.
 */
locationHistoryRouter.use(requireIntegrationCredentials).get(
  '/',
  async ({ integrationCredentials, query, status, t, user }) => {
    const range = parseHistoryRange(query.start, query.end)
    if (range === 'unparseable') {
      return status(400, { message: t('errors.locationHistory.rangeRequired') })
    }
    if (range === 'not-ascending') {
      return status(400, { message: t('errors.locationHistory.rangeInvalid') })
    }

    try {
      return await fetchLocationHistory(user.id, integrationCredentials, {
        range,
        statsRange: parseStatsRange(query.statsStart, query.statsEnd),
        timezone: query.timezone,
      }, {
        home: t('frequentPlaces.home'),
        work: t('frequentPlaces.work'),
        school: t('frequentPlaces.school'),
      })
    } catch (err) {
      const failure = providerFailure(err, t)
      return status(failure.code, { message: failure.message })
    }
  },
  {
    query: t.Object({
      start: t.String(),
      end: t.String(),
      statsStart: t.Optional(t.String()),
      statsEnd: t.Optional(t.String()),
      timezone: t.Optional(t.String()),
    }),
    detail: {
      tags: ['Location'],
      summary: 'Location history for a time range',
      description:
        'Stops and trips in order, plus daily distance totals.\n\nEach stop is named by where the user was: their saved place within about 50 m (Home, Work, School) or 25 m (other bookmarks), or whose mapped footprint holds the stop, with `bookmarkId` set; else the venue or named building holding it (an airport reads with its terminal: "LaGuardia Airport · Terminal B"); else a business clearly visited (alone in its building, or a long stay right at it), never a fixture such as an ATM or ticket machine; else the street address there. The tracker\'s own name is the last fallback. A stop right before or after a flight takes the airport\'s name.\n\nA flown stretch (fixes over 250 km/h, or at cruising altitude, covering 100 km or more) is split out as `mode: "flight"` with `flight.from`/`flight.to` (airport with IATA `code`, else the city) and a great-circle `geometry`. A trip fast and long enough is a flight from its ends alone, even while it is ongoing (`flight.to` null until it lands). A trip the tracker couldn\'t classify has `mode: "unknown"`.\n\nA remaining trip the tracker labelled driving (or an implausibly fast walk) is checked against the transit timetable; when the fixes and a scheduled ride agree, it is returned with `mode: "transit"`, `transitLegs` (line, boarding and alighting stations, times, route shape) and a `geometry` snapped to the route shapes.',
    },
  },
)

/** Past visits at a coordinate, shown on the place page. Same credential headers as above. */
locationHistoryRouter.use(requireIntegrationCredentials).get(
  '/place',
  async ({ integrationCredentials, query, status, t, user }) => {
    const request = parsePlaceVisitQuery(query)
    if (!request) {
      return status(400, {
        message: t('errors.locationHistory.coordinatesRequired'),
      })
    }

    try {
      return await fetchPlaceVisitHistory(user.id, integrationCredentials, request)
    } catch (err) {
      const failure = providerFailure(err, t)
      return status(failure.code, { message: failure.message })
    }
  },
  {
    query: t.Object({
      lat: t.String(),
      lng: t.String(),
      minLat: t.Optional(t.String()),
      minLng: t.Optional(t.String()),
      maxLat: t.Optional(t.String()),
      maxLng: t.Optional(t.String()),
      radius: t.Optional(t.String()),
      recentLimit: t.Optional(t.String()),
    }),
    detail: { tags: ['Location'], summary: 'Visit history for a place' },
  },
)

export default locationHistoryRouter
