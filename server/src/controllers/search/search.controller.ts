import { TRAILS_GROUP_ID, withTrailSummaries } from '../../lib/category/trails'
import { Elysia, t } from 'elysia'
import { makeClientRateLimit, makeUserRateLimit } from '../../middleware/rate-limit.middleware'
import { optionalAuth, requireAuth } from '../../middleware/auth.middleware'
import { searchAlongNavRoute } from '../../services/directions/route-search.service'
import { alongRouteCategories } from '../../services/directions/along-route-categories.service'
import * as searchService from '../../services/search/search.service'
import * as brandService from '../../services/search/brand.service'
import { integrationManager } from '../../services/integrations'
import {
  IntegrationCapabilityId,
  IntegrationId,
} from '../../types/integration.types'
import { OverpassIntegration } from '../../services/integrations/overpass/overpass-integration'
import { categoryService } from '../../services/search/category.service'
import { categoryPalette } from '../../lib/category/category-palette'
import { getPresetById, getPresetFields } from '../../lib/osm/osm-presets'
import { logError } from '../../lib/logger'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import {
  alongRouteCategoriesResponseSchema,
  alongRouteResponseSchema,
  brandSearchResponseSchema,
  categoriesResponseSchema,
  categoryPaletteResponseSchema,
  categorySchema,
  categorySearchResponseSchema,
  jsonResponse,
  placeTypeLabelsResponseSchema,
  searchResponseSchema,
} from './search.schemas'

const searchRouter = new Elysia({ prefix: '/search' })
  .use(i18nPlugin)
  .use(optionalAuth)
  .use(makeClientRateLimit({ name: 'search', limit: 300 }))

  .get(
    '/',
    async ({ query, user, language, request }) => {
      const {
        q: searchQuery = '',
        lat,
        lng,
        radius = 10000,
        maxResults = 50,
        autocomplete = false,
      } = query

      const searchResults = await searchService.search(
        user?.id ?? '',
        {
          query: searchQuery,
          lat: lat ? parseFloat(lat) : undefined,
          lng: lng ? parseFloat(lng) : undefined,
          radius: parseInt(radius.toString()),
          maxResults: parseInt(maxResults.toString()),
          autocomplete: autocomplete === 'true' || autocomplete === true,
        },
        language,
        // Propagate client disconnect (user kept typing) so the upstream
        // Barrelman request is aborted instead of running to completion.
        request.signal,
      )

      return searchResults
    },
    {
      query: t.Object({
        q: t.Optional(t.String()),
        lat: t.Optional(t.String({ description: 'Latitude to bias results toward. Places are only searched when lat and lng are both given.' })),
        lng: t.Optional(t.String({ description: 'Longitude to bias results toward.' })),
        radius: t.Optional(t.Union([t.String(), t.Number()])),
        maxResults: t.Optional(t.Union([t.String(), t.Number()])),
        autocomplete: t.Optional(t.Union([t.String(), t.Boolean()])),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Search for places',
        description:
          'Place matches are ranked by text relevance decayed with distance from lat/lng, so nearby matches lead and a distant match surfaces only when nothing closer matches. Exact-name cities and towns are listed first.\n\n' +
          'A full search (`autocomplete=false`) carries `match` when the query clearly means one result: a typed coordinate, the category it names (a category scoring 0.8 or more), a brand named exactly what was typed, the nearest address with the typed house number and street, or a top-ranked place or transit line whose name holds every typed word and that no other place nearby shares. Clients open it directly instead of listing results.\n\n' +
          'Every response also carries `intent`: `lookup` for a name or address, `browse` for a category with filters category search can apply exactly (`category`, `attributes`, `tags`, `openNow`, `openUntil` and `openAt`, e.g. "cafes with outdoor seating open now", "cafes open until 10pm" or "bakeries open at 6am"), or `ask` for a query that needs judgement, such as "quiet cafe for a date" or a question.',
        responses: { 200: jsonResponse(searchResponseSchema, 'Results, with lightweight ones when `autocomplete` is set') },
      },
    },
  )

  .post(
    '/route',
    async ({ body, status, t }) => {
      const { route, ...options } = body

      try {
        const results = await searchService.searchAlongRoute(route, options)

        return {
          route,
          results,
          totalCount: results.length,
          executedAt: new Date().toISOString(),
        }
      } catch (err) {
        logError('Error executing route search', err)
        return status(500, {
          message:
            err instanceof Error
              ? err.message
              : t('errors.search.routeSearchFailed'),
        })
      }
    },
    {
      body: t.Object({
        route: t.Object({
          type: t.Literal('LineString'),
          coordinates: t.Array(
            t.Array(t.Number(), { minItems: 2, maxItems: 2 }),
          ),
        }),
        query: t.Optional(t.String()),
        buffer: t.Optional(t.Number({ minimum: 100, maximum: 50000 })),
        categories: t.Optional(t.Array(t.String())),
        tags: t.Optional(t.Record(t.String(), t.String())),
        limit: t.Optional(t.Number({ minimum: 1, maximum: 500 })),
        semantic: t.Optional(t.Boolean()),
        autocomplete: t.Optional(t.Boolean()),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Search along a route corridor',
      },
    },
  )

  .post(
    '/along-route',
    async ({ body, status, t }) => {
      try {
        return { results: await searchAlongNavRoute(body) }
      } catch (err) {
        logError('Error searching along the navigated route', err)
        return status(500, {
          message: err instanceof Error ? err.message : t('errors.search.routeSearchFailed'),
        })
      }
    },
    {
      body: t.Object({
        route: t.Array(t.Object({ lat: t.Number(), lng: t.Number() }), { minItems: 2, maxItems: 500 }),
        mode: t.Union([t.Literal('walking'), t.Literal('cycling'), t.Literal('driving')]),
        query: t.Optional(t.String()),
        categories: t.Optional(t.Array(t.String())),
        limit: t.Optional(t.Number({ minimum: 1, maximum: 20 })),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Search ahead on the route being navigated',
        description:
          'Finds places within a corridor around the route still ahead (250 m walking, 500 m cycling, '
          + '2 km driving), ordered by distance along it. Each result carries `alongDistance` in metres '
          + 'and `detourSeconds`: the extra time stopping there adds over staying on the route, or null '
          + 'when the detour could not be routed. Send the remaining route from the current position, '
          + 'simplified to at most 500 points. `categories` takes any category id, groups included '
          + '(see `/search/along-route/categories`).',
        responses: { 200: jsonResponse(alongRouteResponseSchema, 'Places ahead, ordered by distance along the route') },
      },
    },
  )

  .get(
    '/along-route/categories',
    ({ language }) => alongRouteCategories(language),
    {
      detail: {
        tags: ['Search'],
        summary: 'Get the categories to search ahead on a route',
        description:
          'The categories a traveller is offered while navigating, in display order for each way of travelling. '
          + 'Each is a regular category from `/search/categories` (a preset or a group such as `group/food`), '
          + 'named in the request language; send its `id` as `categories` to `/search/along-route`. '
          + '`shortName` is the label to show on a chip; `name` stays the regular category name.',
        responses: { 200: jsonResponse(alongRouteCategoriesResponseSchema, 'Categories by travel mode') },
      },
    },
  )

  // TODO: Remove client-side category cache. Return category suggestions in search endpoint
  .post(
    '/category',
    async ({ body, status, language, t }) => {
      const { presetId, bounds, maxResults = 30, offset = 0, sort, filter, tags } = body

      try {
        const results = await searchService.searchByCategory(presetId, {
          bounds,
          limit: maxResults,
          offset,
          sort,
          filter,
          tags,
        })

        const preset = getPresetById(presetId)
        const fieldDefinitions = preset ? getPresetFields(preset, language) : []

        return {
          presetId,
          results: presetId === TRAILS_GROUP_ID ? withTrailSummaries(results) : results,
          fieldDefinitions,
          // No total count: a COUNT over a broad category/wide area is expensive.
          // `hasMore` (a full page came back) drives scroll pagination instead.
          hasMore: results.length >= maxResults,
          executedAt: new Date().toISOString(),
        }
      } catch (err) {
        logError('Error executing category search', err)
        return status(500, {
          message:
            err instanceof Error
              ? err.message
              : t('errors.search.categorySearchFailed'),
        })
      }
    },
    {
      body: t.Object({
        presetId: t.String({ minLength: 1 }),
        bounds: t.Object({
          north: t.Number(),
          south: t.Number(),
          east: t.Number(),
          west: t.Number(),
        }),
        maxResults: t.Optional(t.Number({ minimum: 1, maximum: 1000 })),
        offset: t.Optional(t.Number({ minimum: 0 })),
        sort: t.Optional(t.Union([
          t.Literal('relevance'),
          t.Literal('distance'),
          t.Literal('name'),
        ])),
        filter: t.Optional(t.Object({
          access: t.Optional(t.Array(t.String())),
          fee: t.Optional(t.Union([t.Literal('yes'), t.Literal('no')])),
          hasHours: t.Optional(t.Boolean()),
        })),
        tags: t.Optional(t.Record(t.String(), t.String())),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Search by category/preset',
        description:
          'Browses places nearest-first for a preset id from `/search/categories`. Besides kinds of place, '
          + 'presets cover attributes a place has (`outdoor_seating/yes`, `wheelchair/yes`, `takeaway/yes`, …): '
          + 'those match any kind of place whose OSM tags fit one of the preset\'s `tagSets`, and leave out '
          + 'roads, transit platforms and unnamed features. Group ids (`group/seating`, `group/restrooms`, …) '
          + 'browse several kinds of place at once, merged nearest-first. `group/trails` browses '
          + 'trailheads and hiking routes; a route carries `trail { value: { length, ascent } }` in metres, '
          + 'from its mapped line or its `distance` tag, with `ascent` null when the route doesn\'t say.',
        responses: { 200: jsonResponse(categorySearchResponseSchema, 'A page of places, nearest first') },
      },
    },
  )

  // Browse all locations of a brand. Viewport-first, auto-widening when sparse.
  .post(
    '/brand',
    async ({ body, status, language, t }) => {
      const { brandKey, brandName, bounds, lat, lng, minResults, maxResults } = body

      try {
        const { brand, results } = await brandService.searchByBrand(brandKey, {
          brandName,
          bounds,
          lat,
          lng,
          minResults,
          maxResults,
          language,
        })

        return {
          brandKey,
          brand,
          results,
          totalCount: results.length,
          executedAt: new Date().toISOString(),
        }
      } catch (err) {
        logError('Error executing brand search', err)
        return status(500, {
          message:
            err instanceof Error ? err.message : t('errors.search.brandSearchFailed'),
        })
      }
    },
    {
      body: t.Object({
        brandKey: t.String({ minLength: 1 }),
        brandName: t.Optional(t.String()),
        bounds: t.Optional(t.Object({
          north: t.Number(),
          south: t.Number(),
          east: t.Number(),
          west: t.Number(),
        })),
        lat: t.Optional(t.Number()),
        lng: t.Optional(t.Number()),
        minResults: t.Optional(t.Number({ minimum: 1, maximum: 100 })),
        maxResults: t.Optional(t.Number({ minimum: 1, maximum: 1000 })),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Search all locations of a brand',
        responses: { 200: jsonResponse(brandSearchResponseSchema, 'The brand and its locations') },
      },
    },
  )

  // Category palette — PlaceCategory definitions with display labels and theme colors.
  // Must be declared before /categories/:categoryId so "palette" is not treated as an ID.
  .get(
    '/categories/palette',
    () => ({ palette: categoryPalette }),
    {
      detail: {
        tags: ['Search'],
        summary: 'Get PlaceCategory definitions (labels + colors)',
        responses: { 200: jsonResponse(categoryPaletteResponseSchema, 'Every place category') },
      },
    },
  )

  .get(
    '/categories/place-types',
    ({ language }) => ({ labels: categoryService.getPlaceTypeLabels(language) }),
    {
      detail: {
        tags: ['Search'],
        summary: 'Get place type names by map icon',
        description:
          'Maps each place icon name to the place type it stands for, in the request language. Lets clients name a saved place\'s type from its stored icon alone.',
        responses: { 200: jsonResponse(placeTypeLabelsResponseSchema, 'Place type names by icon') },
      },
    },
  )

  // Categories endpoint for loading OSM presets
  .get(
    '/categories',
    async ({ query, language, t, status }) => {
      const { maxResults = 1000 } = query

      try {
        const categories = categoryService.loadCategories(language)
        const limitedCategories = categories.slice(
          0,
          parseInt(maxResults.toString()),
        )

        return {
          categories: limitedCategories,
          totalCount: categories.length,
        }
      } catch (err) {
        logError('Error loading categories', err)
        return status(500, {
          message: t('errors.search.categoriesLoadFailed'),
        })
      }
    },
    {
      query: t.Object({
        maxResults: t.Optional(t.Union([t.String(), t.Number()])),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Get all categories/presets',
        description:
          'Schema presets, plus place attributes (`wheelchair/yes`) and groups (`group/seating`) that '
          + 'gather several kinds of place under one need. Browse any of them with `/search/category`.',
        responses: { 200: jsonResponse(categoriesResponseSchema, 'Categories, up to `maxResults`') },
      },
    },
  )

  // Get a specific category by ID
  .get(
    '/categories/:categoryId',
    async ({ params: { categoryId }, language, t, status }) => {
      try {
        const category = categoryService.getCategoryById(categoryId, language)

        if (!category) {
          return status(404, {
            message: t('errors.notFound.category'),
          })
        }

        return category
      } catch (err) {
        logError('Error getting category', err)
        return status(500, {
          message: t('errors.search.categoryFailed'),
        })
      }
    },
    {
      params: t.Object({
        categoryId: t.String(),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Get a specific category by ID',
        responses: { 200: jsonResponse(categorySchema, 'The category') },
      },
    },
  )

// Raw Overpass QL runs arbitrary load on the Overpass instance, so it is for signed-in users only.
const advancedSearchRouter = new Elysia({ prefix: '/search' })
  .use(i18nPlugin)
  .use(requireAuth)
  .use(makeUserRateLimit({ name: 'search-advanced', limit: 10 }))
  .post(
    '/advanced',
    async ({ body, status, t }) => {
      const { query, maxResults = 100 } = body

      const overpassIntegration =
        integrationManager.getConfiguredIntegrationForSource(
          'osm',
          IntegrationCapabilityId.SEARCH,
        )

      if (!overpassIntegration) {
        return status(503, {
          message: t('errors.search.overpassNotConfigured'),
        })
      }

      const integration =
        integrationManager.getCachedIntegrationInstance(overpassIntegration)

      if (
        !integration ||
        integration.integrationId !== IntegrationId.OVERPASS
      ) {
        return status(503, {
          message: t('errors.search.overpassNotAvailable'),
        })
      }

      try {
        const results = await (
          integration as OverpassIntegration
        ).executeRawQuery(query, maxResults)

        return {
          query,
          results,
          totalCount: results.length,
          executedAt: new Date().toISOString(),
        }
      } catch (err) {
        return status(500, {
          message:
            err instanceof Error
              ? err.message
              : t('errors.search.overpassQueryFailed'),
        })
      }
    },
    {
      body: t.Object({
        query: t.String({ minLength: 1, maxLength: 10_000 }),
        maxResults: t.Optional(t.Number({ minimum: 1, maximum: 1000 })),
      }),
      detail: {
        tags: ['Search'],
        summary: 'Execute advanced Overpass query',
        description: 'Runs raw Overpass QL. Requires signing in; each user can run 10 queries a minute.',
      },
    },
  )

export default new Elysia().use(searchRouter).use(advancedSearchRouter)
