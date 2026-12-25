import { Elysia, t, status } from 'elysia'
import { makeClientRateLimit, tieredRateLimitHandler } from '../../middleware/rate-limit.middleware'
import { RateLimiter } from '../../lib/http/rate-limiter'
import { getSession, permissions } from '../../middleware/auth.middleware.js'
import { lookupEnrichedPlaceByCoordinates } from '../../services/place/place-at-coordinates.service'
import { lookupEnrichedPlaceById } from '../../services/place/place-enrichment.service'
import { lookupPlaceByNameAndLocation } from '../../services/place/place-lookup.service'
import { hasPermission } from '../../services/auth/auth.service'
import { getPermissions } from '../../services/auth/permissions.service'
import { PermissionId } from '../../types/auth.types'
import { SOURCE } from '../../constants/sources.js'
import { WidgetType } from '../../types/place.types'
import { fetchWidgetData } from '../../services/place/widget.service'
import { fetchNearestStreetImage } from '../../services/place/street-imagery.service'
import { getStayOffers } from '../../services/place/stay.service'
import { isValidStay, MAX_STAY_ADULTS } from '../../lib/place/booking/stay-dates'
import { isVenueId, isVenueProvider } from '../../lib/place/booking/booking-venues'
import { getBookingVenues } from '../../services/place/booking-venues.service'
import { getArrivalPoints } from '../../services/place/arrival-points.service'
import { resolveMapLink } from '../../services/place/map-link.service'
import { PLACE_FIELD_SETS, placeFields } from '../../lib/place/watch-fields'
import {
  isGooglePhotoRef,
  resolveGooglePhoto,
} from '../../services/integrations/google-maps/google-photo.service'
import { logError, logger } from '../../lib/logger'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import type { Source } from '../../constants/sources'
import {
  correctListing,
  getPlaceListings,
  searchListingCandidates,
} from '../../services/place/listing-matches.service'
import { NO_CONTENT } from '../../types/api-response.types'
import { withoutBlockedReviews } from '../../lib/moderation/author-key'
import { blockedAuthorKeys, reportedContentKeys } from '../../services/moderation/moderation.service'
import {
  arrivalPointsSchema,
  bookingVenuesSchema,
  jsonResponse,
  listingCandidatesResponseSchema,
  listingsResponseSchema,
  mapLinkSchema,
  placeSchema,
  stayOffersResponseSchema,
  streetImageryResponseSchema,
  widgetResponseSchema,
} from './place.schemas'

const app = new Elysia({ prefix: '/places' })
  .use(i18nPlugin)
  .use(getSession)
  .use(makeClientRateLimit({ name: 'places', limit: 300 }))

// Routes below spend paid upstream quota, so they carry tighter budgets of their own.
const streetImageryLimit = tieredRateLimitHandler({ name: 'street-imagery', signedIn: 60, anonymous: 20 })
const stayOffersLimit = tieredRateLimitHandler({ name: 'stay-offers', signedIn: 30, anonymous: 6 })
// Past this, details are served from the free providers only.
const premiumDetailsLimiter = new RateLimiter(200, 60 * 60_000)

// Get place by looking up source+id or name+lat+lng
app.get(
  '/details',
  async (ctx) => {
    const { query, user, language, t, status } = ctx
    const { source, id, name, lat, lng, radius = 500, inside, fields } = query

    const isIdLookup = Boolean(source) && Boolean(id)
    const isNameLocationLookup = Boolean(name) && lat !== undefined && lng !== undefined
    const isCoordinateLookup =
      (lat !== undefined && lng !== undefined) &&
      !isIdLookup &&
      !isNameLocationLookup

    // Check for at least one valid lookup parameter
    if (!isIdLookup && !isNameLocationLookup && !isCoordinateLookup) {
      return status(400, {
        message: t('errors.place.invalidParams'),
      })
    }

    // Check if user has premium data provider access
    const userPerms = user ? await getPermissions(user.id) : []
    const premiumData =
      hasPermission(userPerms, PermissionId.PREMIUM_DATA_PROVIDERS) &&
      premiumDetailsLimiter.hit(user!.id) === 0

    let place = null

    try {
      if (isIdLookup) {
        // TODO: Move this logic to a helper function
        // Special case for OSM provider: validate format
        if (source === SOURCE.OSM) {
          const [osmType] = id?.includes('/')
            ? id.split('/')
            : [null, id]

          if (!osmType || !['node', 'way', 'relation', 'intersection'].includes(osmType)) {
            return status(400, {
              message: t('errors.place.invalidOsmType'),
            })
          }
        }
        
        // Special case for Geoapify: Extract OSM ID and redirect to OSM lookup
        // Geoapify is not a primary data source, only used for geocoding/routing
        if (source === SOURCE.GEOAPIFY) {
          const { integrationManager } = await import('../../services/integrations/index.js')
          const { IntegrationId, IntegrationCapabilityId } = await import('../../types/integration.enums.js')
          
          // Get the Geoapify integration with placeInfo capability
          const geoapifyRecords = integrationManager
            .getConfiguredIntegrationsByCapability(IntegrationCapabilityId.PLACE_INFO)
            .filter((int) => int.integrationId === IntegrationId.GEOAPIFY)
          
          if (!geoapifyRecords.length) {
            return status(500, {
              message: t('errors.integration.notAvailable'),
            })
          }
          
          const geoapifyIntegration = integrationManager.getCachedIntegrationInstance(geoapifyRecords[0])
          
          if (!geoapifyIntegration?.capabilities.placeInfo) {
            return status(500, {
              message: t('errors.integration.notAvailable'),
            })
          }
          
          const geoapifyPlace = await geoapifyIntegration.capabilities.placeInfo.getPlaceInfo(id!)
          
          if (!geoapifyPlace) {
            return status(404, {
              message: t('errors.notFound.place'),
            })
          }
          
          const osmId = geoapifyPlace?.externalIds?.[SOURCE.OSM]
          
          if (osmId) {
            // If OSM ID exists, get enriched data from OSM
            logger.debug(`[place.controller] Geoapify place ${id} → OSM ${osmId}`)
            place = await lookupEnrichedPlaceById(SOURCE.OSM, osmId, {
              userId: user?.id,
              language,
              premiumData,
            })
          } else {
            // No OSM ID, return Geoapify data as-is
            logger.debug(`[place.controller] Geoapify place ${id} has no OSM ID, returning Geoapify data`)
            place = geoapifyPlace
          }
        } else {
          place = await lookupEnrichedPlaceById(source!, id!, {
            userId: user?.id,
            language,
            premiumData,
          })
        }
      } else if (isNameLocationLookup) {
        const coordinates = {
          lat: lat!,
          lng: lng!,
        }

        // Resolve the name and point to a place...
        place = await lookupPlaceByNameAndLocation(name!, coordinates, {
          userId: user?.id,
          radius: Math.round(radius),
          language,
        })

        // ...then look it up again by the id that resolved to, so this route
        // answers with the same place the id route does.
        //
        // The name lookup returns whatever the provider search found, and that
        // is not an enriched place: no widget descriptors, so no departures,
        // no OSM tags, no related places. A transit station reached this way
        // rendered as a name, an address and a phone number, while the very
        // same node reached by id showed its whole board. Both URLs name one
        // place and should answer alike.
        // Its OWN id, not `externalIds[OSM]` — those can point at a different
        // object entirely. Here the node the name resolved to carried an
        // external id for the platform WAY beside it, and enriching that
        // opened "Brooklyn Bridge-City Hall (4,5,6,<6>)" instead of the
        // station a tap on the map opens.
        const [idSource, ...idRest] = (place?.id ?? '').split('/')
        const resolvedOsmId = idSource === SOURCE.OSM ? idRest.join('/') : null
        if (resolvedOsmId) {
          place =
            (await lookupEnrichedPlaceById(SOURCE.OSM, resolvedOsmId, {
              userId: user?.id,
              language,
              premiumData,
            })) ?? place
        }
      } else if (isCoordinateLookup) {
        place = await lookupEnrichedPlaceByCoordinates(lat!, lng!, {
          userId: user?.id,
          radius: Math.round(radius),
          language,
          addressOnly: true,
          inside,
          premiumData,
        })
      }

      if (!place) {
        return status(404, {
          message: t('errors.place.notFoundWithParams'),
        })
      }

      if (user) {
        const [blocked, reported] = await Promise.all([blockedAuthorKeys(user.id), reportedContentKeys(user.id)])
        place = withoutBlockedReviews(place, blocked, reported)
      }
      return placeFields(place, fields)
    } catch (err) {
      logError('Error in place lookup', err)
      return status(500, {
        message: t('errors.place.retrievalError'),
      })
    }
  },
  {
    query: t.Object({
      source: t.Optional(t.Enum(SOURCE)),
      id: t.Optional(t.String()),
      name: t.Optional(t.String()),
      lat: t.Optional(t.Number()),
      lng: t.Optional(t.Number()),
      radius: t.Optional(t.Number()),
      inside: t.Optional(t.Boolean({
        description:
          'Coordinate lookups: return a named place only when the coordinate lies inside its area, as for where the user '
          + 'stands. A point place nearby, such as a statue, gives the address instead.',
      })),
      lang: t.Optional(t.String()),
      fields: t.Optional(t.Union(PLACE_FIELD_SETS.map((set) => t.Literal(set)), {
        description:
          '`watch`: the subset a watch place page shows, in the same shape: name, type, icon, the geometry\'s centre, '
          + 'address, phone, opening hours, rating, time zone and the caller\'s bookmark. Photos, reviews, amenities, '
          + 'tags, widgets and related places are left out, keeping the response under 20 KB.',
      })),
    }),
    detail: {
      tags: ['Places'],
      summary: 'Get place details by ID, name/location, or coordinates',
      description:
        'Lookup and enrich place data. Supports ID-based lookup (source+id; source `web` is a business Ask found on its own website, kept for a day), name-based lookup (name+lat+lng), or coordinate-based lookup (lat+lng). Coordinate-based lookups reverse geocode; when the coordinate lands on a named place, that place is returned fully enriched with its center pinned to the coordinate, otherwise the coordinate itself with its address. Users with premium data get premium providers for up to 200 lookups an hour, then free providers only.',
      responses: { 200: jsonResponse(placeSchema, 'The place') },
    },
  },
)

// Fetch widget data by type
app.get(
  '/widgets/:type',
  async (ctx) => {
    const { params, query, status } = ctx as typeof ctx & { status?: any }
    const widgetType = params.type as WidgetType

    // Validate widget type
    if (!Object.values(WidgetType).includes(widgetType)) {
      return status(400, {
        message: `Unknown widget type: ${widgetType}`,
      })
    }

    try {
      const result = await fetchWidgetData(widgetType, query as Record<string, string>)
      return result
    } catch (err) {
      logError(`Error fetching widget data (${widgetType})`, err)
      return status(500, {
        message: err instanceof Error ? err.message : 'Error fetching widget data',
      })
    }
  },
  {
    params: t.Object({
      type: t.String(),
    }),
    query: t.Record(t.String(), t.Optional(t.String())),
    detail: {
      tags: ['Places'],
      summary: 'Get widget data for a place',
      description:
        'Fetch additional widget data (transit departures, etc.) separately from the base place lookup. Query parameters vary by widget type.',
      responses: { 200: jsonResponse(widgetResponseSchema, "The widget's data") },
    },
  },
)

app.get(
  '/arrival-points',
  async ({ query, status }) => {
    const { id, lat, lng, mode } = query
    if (!id && (lat === undefined || lng === undefined)) {
      return status(400, { message: 'Pass an id, or lat and lng' })
    }
    try {
      return await getArrivalPoints({ id, lat, lng }, mode)
    } catch (err) {
      logError('Error fetching arrival points', err)
      return status(500, {
        message: err instanceof Error ? err.message : 'Error fetching arrival points',
      })
    }
  },
  {
    query: t.Object({
      id: t.Optional(t.String({ minLength: 1, examples: ['osm/way/158042008'] })),
      lat: t.Optional(t.Number()),
      lng: t.Optional(t.Number()),
      mode: t.Optional(t.String({ examples: ['driving', 'transit'] })),
    }),
    detail: {
      tags: ['Places'],
      summary: 'Get precise destinations in or around a large place',
      description:
        "Named, public places a trip can end at instead of a large place's centre: an airport's terminals in any mode, and with `mode` set to `driving` or `multi`, parking at airports, campuses, hospitals, stadiums, malls, theme parks and zoos. Garages come before surface lots. Pass the place's `id`, or `lat`/`lng` for a point. When the place is not itself one of these (a terminal, a pin on a runway), the smallest such area containing it is used. Returns that area as `parent`, or `parent: null` and no places when there is none.",
      responses: { 200: jsonResponse(arrivalPointsSchema, 'The containing area and the places to arrive at in it') },
    },
  },
)

app.get(
  '/resolve-link',
  async ({ query, status }) => {
    try {
      const link = await resolveMapLink(query.url)
      return link ?? status(422, { message: 'The link names no place' })
    } catch (err) {
      logError('Error resolving a map link', err)
      return status(502, { message: 'The link could not be followed' })
    }
  },
  {
    query: t.Object({
      url: t.String({ minLength: 1, maxLength: 2048, examples: ['https://maps.app.goo.gl/abc123', 'https://maps.apple.com/?ll=35.22,-80.84&q=Coffee'] }),
    }),
    detail: {
      tags: ['Places'],
      summary: 'Read a Google or Apple Maps link',
      description:
        "Reads a Google Maps (`maps.google.com`, `www.google.com/maps`, `maps.app.goo.gl`, `goo.gl/maps`) or Apple Maps (`maps.apple.com`) link into a point, a name and an intent: `place` to open it, or `directions` for a destination (`daddr`, `destination`, `/maps/dir/`). Short links are followed here, only through map hosts, so clients never fetch a third-party page. A link that names an address or a search rather than a point returns it as `query`. Answers 422 when the link names no place.",
      responses: { 200: jsonResponse(mapLinkSchema, 'What the link points at') },
    },
  },
)

// Nearest street-level imagery to a coordinate (Mapillary). Powers the
// floating street view preview on the place detail.
app.get(
  '/street-imagery',
  async (ctx) => {
    const { query, status, t } = ctx
    const lat = parseFloat(query.lat as string)
    const lng = parseFloat(query.lng as string)

    if (Number.isNaN(lat) || Number.isNaN(lng)) {
      return status(400, { message: t('errors.place.coordinatesRequired') })
    }

    try {
      const preview = await fetchNearestStreetImage(lat, lng)
      return { preview }
    } catch (err) {
      logError('Error fetching street imagery', err)
      return status(500, {
        message: err instanceof Error ? err.message : 'Error fetching street imagery',
      })
    }
  },
  {
    beforeHandle: streetImageryLimit,
    query: t.Object({
      lat: t.String(),
      lng: t.String(),
    }),
    detail: {
      tags: ['Places'],
      summary: 'Get nearest street-level image to a coordinate',
      responses: { 200: jsonResponse(streetImageryResponseSchema, 'The nearest image, or `preview: null` when there is none') },
      description: 'Each signed-in user can make 60 requests a minute; signed-out callers 20 per IP.',
    },
  },
)

// Every seller's price for the hotel at a place, for one set of dates and guests.
app.get(
  '/photos/google/:ref',
  async ({ params, set, status, redirect }) => {
    if (!isGooglePhotoRef(params.ref)) return status(404, 'Not found')
    const photo = await resolveGooglePhoto(params.ref)
    if (photo === 'not-configured') return status(501, 'Google Maps is not configured')
    if (photo === 'not-found') return status(404, 'Not found')
    set.headers['cache-control'] = 'public, max-age=21600'
    return redirect(photo.location, 302)
  },
  {
    params: t.Object({ ref: t.String() }),
    detail: {
      tags: ['Places'],
      summary: 'Open a Google place photo',
      description:
        'Redirects to the image for a photo reference from a Google place, so clients never see the Google API key. 404 for an unknown reference, 501 when Google Maps is not configured.',
    },
  },
)

app.get(
  '/stay-offers',
  async (ctx) => {
    const { query, status, t } = ctx
    if (!isValidStay(query.checkin, query.checkout)) {
      return status(400, { message: t('errors.place.invalidStay') })
    }
    try {
      const offers = await getStayOffers(query.source as Source, query.id, {
        checkin: query.checkin,
        checkout: query.checkout,
        adults: query.adults ?? 2,
        currency: query.currency?.toUpperCase() ?? 'USD',
        guestNationality: query.nationality?.toUpperCase() ?? 'US',
      })
      return { offers }
    } catch (err) {
      logError('Error fetching stay offers', err)
      return status(502, { message: err instanceof Error ? err.message : 'Error fetching stay offers' })
    }
  },
  {
    beforeHandle: stayOffersLimit,
    query: t.Object({
      source: t.String({ minLength: 1, description: 'Place source, e.g. osm' }),
      id: t.String({ minLength: 1, description: 'Place id within its source, e.g. node/4176535246' }),
      checkin: t.String({ pattern: '^\\d{4}-\\d{2}-\\d{2}$', description: 'YYYY-MM-DD' }),
      checkout: t.String({ pattern: '^\\d{4}-\\d{2}-\\d{2}$', description: 'YYYY-MM-DD' }),
      adults: t.Optional(t.Numeric({ minimum: 1, maximum: MAX_STAY_ADULTS, default: 2 })),
      currency: t.Optional(t.String({ pattern: '^[A-Za-z]{3}$', description: 'ISO 4217, default USD' })),
      nationality: t.Optional(t.String({ pattern: '^[A-Za-z]{2}$', description: 'ISO 3166-1 alpha-2, default US' })),
    }),
    detail: {
      tags: ['Places'],
      summary: "Compare sellers' prices for a hotel",
      description:
        'One offer per seller from Google Hotels (SerpApi) and from our booking partner (LiteAPI, `bookHere`), each with its nightly price before taxes, the stay total with taxes and fees, free cancellation, and a link to that seller\'s page for these dates. The hotel is matched to each source once, by name within 250 m, and stored in the match store (`google_hotels`, `liteapi`), a miss included. `offers` is null when no source is configured or none lists the hotel. Stays run 1 to 30 nights. Cached for 30 minutes. Each signed-in user can make 30 requests a minute; signed-out callers 6 per IP.',
      responses: { 200: jsonResponse(stayOffersResponseSchema, "Each seller's offer") },
    },
  },
)

const placeKey = {
  source: t.String({ description: 'Source of the place, e.g. `osm`', examples: ['osm'] }),
  id: t.String({ description: 'Id in that source, e.g. `node/6493733562`', examples: ['node/6493733562'] }),
}
const providerKey = t.String({
  pattern: '^[a-z][a-z0-9_-]{1,31}$',
  description: 'Provider of the listing, e.g. `google`, `foursquare`',
})

// Matches are shared map data: one correction changes the place for every user.
app.group('/listings', (listings) =>
  listings
    .use(permissions(PermissionId.PLACES_LISTINGS_WRITE))
    .get(
      '/',
      async ({ query, language }) => ({
        listings: await getPlaceListings(query.source as Source, query.id, { language }),
      }),
      {
        query: t.Object(placeKey),
        detail: {
          tags: ['Places'],
          summary: 'Get the business listings a place is matched to',
          description:
            'One entry per provider the place can be matched at: the matched listing (null for none), whether a person confirmed it, and whether candidates can be searched.',
          responses: { 200: jsonResponse(listingsResponseSchema, 'One entry per provider') },
        },
      },
    )
    .get(
      '/candidates',
      async ({ query, language }) => ({
        candidates: await searchListingCandidates(query.source as Source, query.id, query.provider, {
          query: query.q,
          language,
        }),
      }),
      {
        query: t.Object({ ...placeKey, provider: providerKey, q: t.Optional(t.String({ maxLength: 200 })) }),
        detail: {
          tags: ['Places'],
          summary: 'Search nearby listings at one provider',
          description: 'Listings within 500 m of the place, nearest first. `q` defaults to the place name.',
          responses: { 200: jsonResponse(listingCandidatesResponseSchema, 'Nearby listings, nearest first') },
        },
      },
    )
    .put(
      '/',
      async ({ body, status, t }) => {
        if (body.providerPlaceId && isVenueProvider(body.provider) && !isVenueId(body.provider, body.providerPlaceId)) {
          return status(400, { message: t('errors.place.listingInvalid') })
        }
        const stored = await correctListing(body.source as Source, body.id, body.provider, body.providerPlaceId)
        if (!stored) return status(400, { message: t('errors.place.listingUnsupported') })
        return status(204)
      },
      {
        body: t.Object({
          ...placeKey,
          provider: providerKey,
          providerPlaceId: t.Nullable(t.String({ minLength: 1, maxLength: 255 })),
        }),
        detail: {
          tags: ['Places'],
          summary: 'Correct the listing a place is matched to',
          description:
            'Sets the listing for one provider, or `providerPlaceId: null` for none. Stored as a confirmed match that automatic matching never replaces. OSM places only. Booking sites (`opentable`, `resy`, `booking`, `expedia`) take the venue id parsed from its page URL, e.g. `r/<slug>` or `us/<hotel>`; anything else is a 400.',
          responses: { 204: NO_CONTENT },
        },
      },
    ),
)

// The place's own page on each booking site, so links open the venue rather than a search.
app.get(
  '/booking-venues',
  async ({ query, status }) => {
    try {
      return await getBookingVenues(query.source as Source, query.id)
    } catch (err) {
      logError('Error fetching booking venues', err)
      return status(502, { message: err instanceof Error ? err.message : 'Error fetching booking venues' })
    }
  },
  {
    query: t.Object(placeKey),
    detail: {
      tags: ['Places'],
      summary: "Get a place's venues on booking sites",
      description:
        'Venue ids on OpenTable, Resy, Booking.com and Expedia from the match store, keyed by provider, plus `unlisted`: sites a person marked as not listing the place. A booking page tagged on the place (`reservation:website`, `website:booking`, …) fills its site in on first request, unconfirmed.',
      responses: { 200: jsonResponse(bookingVenuesSchema, 'Venue ids by booking site, and the sites not listing the place') },
    },
  },
)


export default app
