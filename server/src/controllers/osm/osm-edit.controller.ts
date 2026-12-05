import { Elysia, t } from 'elysia'
import { requireAuth } from '../../middleware/auth.middleware'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import type { Language } from '../../lib/i18n/languages'
import type { CategoryResult } from '../../types/search.types'
import {
  getPresetById,
  getPresetFields,
  getPrimaryTag,
  matchTags,
} from '../../lib/osm/osm-presets'
import { categoryService } from '../../services/search/category.service'
import { searchBrands, type NsiBrand } from '../../lib/osm/nsi'
import { suggestTagUpgrades } from '../../lib/osm/tag-upgrades'
import { suggestKeys, suggestValues } from '../../lib/osm/taginfo'
import {
  getLiveElement,
  submitEdit,
  getPendingEdits,
  getEditHistory,
  OsmEditError,
} from '../../services/osm/osm-edit.service'
import type { OsmElementType } from '../../types/osm-edit.types'
import { integrationManager } from '../../services/integrations'
import { IntegrationId } from '../../types/integration.enums'
import type { OverpassIntegration } from '../../services/integrations/overpass/overpass-integration'
import { getOsmConfig } from '../../config/osm.config'
import { logError } from '../../lib/logger'
import { metersBetween } from '../../lib/geo/distance'
import { resolveWebPlace } from '../../services/web-place/web-place-listings.service'
import { makeIpRateLimit } from '../../middleware/rate-limit.middleware'
import { overpassString, overpassTagFilter } from '../../lib/osm/overpass-ql'

const OSM_ELEMENT_TYPE = t.Union([
  t.Literal('node'),
  t.Literal('way'),
  t.Literal('relation'),
])

function editErrorStatus(error: OsmEditError): number {
  switch (error.code) {
    case 'not_connected': return 403
    case 'conflict': return 409
    case 'gone': return 410
    case 'invalid': return 400
    default: return 502
  }
}

/** A preset as the picker shows it, with the app's own resolved POI icon. */
function presetSummary(category: CategoryResult) {
  return {
    id: category.id,
    name: category.name,
    iconName: category.iconName ?? 'MapPin',
    iconPack: category.iconPack ?? 'lucide',
    iconCategory: category.iconCategory ?? 'default',
    geometry: category.geometry,
    tags: category.tags,
    addTags: category.addTags,
  }
}

/**
 * The place type a chain belongs to, so picking "McDonald's" straight from the
 * type search can set the type and the chain's tags in one step.
 */
function brandWithPreset(brand: NsiBrand, language: Language) {
  const match = matchTags(brand.tags, 'point')
  const category = match
    ? categoryService.getCategoryById(match.preset.id, language)
    : null
  if (!category) return null
  return { brand, preset: presetSummary(category) }
}

function presetPayload(presetId: string, language: Language) {
  const preset = getPresetById(presetId)
  const category = categoryService.getCategoryById(presetId, language)
  if (!preset || !category) return null
  return {
    ...presetSummary(category),
    fields: getPresetFields(preset, language),
  }
}

/**
 * Public read routes live on their own instance: `.use(requireAuth)` guards
 * every route on an instance no matter where it is declared (see
 * osm-oauth.controller.ts), so the authed routes get a separate one and the
 * two are merged at the bottom.
 */
const publicApi = new Elysia({ prefix: '/osm' })
  .use(i18nPlugin)
  .use(makeIpRateLimit({ name: 'osm-public', limit: 120 }))

/**
 * GET /osm/presets/search — Search tagging presets by name for the picker.
 */
publicApi.get(
  '/presets/search',
  ({ query, language }) => {
    const results = categoryService
      .searchCategories(query.q, language, 20)
      .filter((c) => !query.geometry || c.geometry.includes(query.geometry))
      .slice(0, 12)
      .map(presetSummary)

    // Chains are offered alongside place types: someone adding a McDonald's
    // types its name, not "Fast Food". Only strong matches, since a loose hit
    // on a common word would bury the type the user is actually after.
    const brands = searchBrands(query.q, {
      country: query.cc?.toLowerCase(),
      limit: 3,
      minScore: 60,
    })
      .map((brand) => brandWithPreset(brand, language))
      .filter((entry) => entry !== null)

    return { results, brands }
  },
  {
    query: t.Object({
      q: t.String(),
      cc: t.Optional(t.String({ maxLength: 2 })),
      geometry: t.Optional(
        t.Union([t.Literal('point'), t.Literal('area'), t.Literal('line'), t.Literal('vertex')]),
      ),
    }),
    detail: {
      tags: ['OSM'],
      summary: 'Search OSM tagging presets and chains',
      description:
        'Searches the same category index the app search uses, so curated aliases ("bike rack") resolve.',
    },
  },
)

/**
 * GET /osm/presets/:id — A preset with its editable field definitions.
 * Wildcard route: preset ids contain slashes (e.g. "amenity/cafe").
 */
publicApi.get(
  '/presets/*',
  ({ params, status, language }) => {
    const payload = presetPayload(params['*'], language)
    if (!payload) return status(404, { message: 'Preset not found' })
    return payload
  },
  {
    detail: {
      tags: ['OSM'],
      summary: 'Get a tagging preset with field definitions',
    },
  },
)

/**
 * GET /osm/element/:type/:id — Live element from the OSM API, with the
 * matched preset and field definitions for prefilling the edit form.
 */
publicApi.get(
  '/element/:type/:id',
  async ({ params, status, language }) => {
    try {
      const element = await getLiveElement(
        params.type as OsmElementType,
        params.id,
      )
      const geometryHint = element.type === 'node' ? 'point' : 'area'
      const match = matchTags(element.tags, geometryHint)
      const preset = match ? presetPayload(match.preset.id, language) : null
      return { element, preset }
    } catch (error: any) {
      if (error instanceof OsmEditError) {
        return status(editErrorStatus(error), { message: error.message })
      }
      logError('Failed to fetch OSM element', error)
      return status(502, { message: 'Failed to fetch element from OpenStreetMap' })
    }
  },
  {
    params: t.Object({
      type: OSM_ELEMENT_TYPE,
      id: t.Numeric(),
    }),
    detail: {
      tags: ['OSM'],
      summary: 'Fetch a live OSM element for editing',
    },
  },
)

/**
 * GET /osm/duplicates — Nearby elements matching a preset's primary tags,
 * so a new POI isn't added on top of an existing one.
 */
publicApi.get(
  '/duplicates',
  async ({ query, status }) => {
    const preset = getPresetById(query.presetId)
    if (!preset) return status(404, { message: 'Preset not found' })

    // Match on the primary feature tag only: a sub-preset like
    // amenity/cafe/coffee_shop should surface every nearby cafe, not just
    // ones sharing its cuisine.
    const primary = getPrimaryTag(preset.tags)
    if (!primary) return { results: [] }

    const { key, value } = primary
    const selector = value === '*' ? `[${overpassString(key)}]` : overpassTagFilter({ [key]: value })
    const radius = query.radius ?? 100
    const overpassQuery = `[out:json][timeout:10];(node${selector}(around:${radius},${query.lat},${query.lng});way${selector}(around:${radius},${query.lat},${query.lng}););out tags center 10;`

    const configured = integrationManager
      .getConfiguredIntegrations()
      .find((i) => i.integrationId === IntegrationId.OVERPASS)
    const instance = configured
      ? integrationManager.getCachedIntegrationInstance(configured)
      : null
    if (!instance) return { results: [] }

    try {
      const places = await (instance as OverpassIntegration).executeRawQuery(
        overpassQuery,
        10,
      )
      return {
        results: places.flatMap((place) => {
          const center = place.geometry?.value?.center
          if (!center) return []
          return [{
            osm: place.externalIds.osm,
            name: place.name?.value ?? null,
            placeType: place.placeType?.value ?? null,
            lat: center.lat,
            lng: center.lng,
            distanceM: Math.round(
              metersBetween(query, center),
            ),
          }]
        }),
      }
    } catch (error) {
      // A duplicate check should never block adding a POI.
      logError('OSM duplicate check failed', error)
      return { results: [] }
    }
  },
  {
    query: t.Object({
      lat: t.Numeric(),
      lng: t.Numeric(),
      presetId: t.String(),
      radius: t.Optional(t.Numeric({ minimum: 10, maximum: 500 })),
    }),
    detail: {
      tags: ['OSM'],
      summary: 'Find nearby elements matching a preset',
      description:
        'Checks Overpass for existing elements with the same primary tags near a point, to avoid duplicate POIs.',
    },
  },
)

/**
 * POST /osm/tags/upgrades — Suggested updates for a feature's tags.
 */
publicApi.post(
  '/tags/upgrades',
  ({ body }) => suggestTagUpgrades(body.tags, body.geometry),
  {
    body: t.Object({
      tags: t.Record(t.String(), t.String()),
      geometry: t.Optional(
        t.Union([t.Literal('point'), t.Literal('vertex'), t.Literal('area')]),
      ),
    }),
    detail: {
      tags: ['OSM'],
      summary: 'Suggest tag upgrades',
      description:
        'Mirrors iD\'s outdated-tags check: replaces deprecated tags, adds tags the matched preset implies, and applies Name Suggestion Index brand tags when the name matches a chain. Returns the changes and the matched brand, if any.',
    },
  },
)

/**
 * GET /osm/brands/search — Brand suggestions for a name, within a preset.
 */
publicApi.get(
  '/brands/search',
  ({ query, status }) => {
    const preset = getPresetById(query.presetId)
    if (!preset) return status(404, { message: 'Preset not found' })

    const primary = getPrimaryTag(preset.tags)
    if (!primary) return { results: [] }

    return {
      results: searchBrands(query.q, {
        kv: `${primary.key}/${primary.value}`,
        country: query.cc?.toLowerCase(),
      }),
    }
  },
  {
    query: t.Object({
      q: t.String(),
      presetId: t.String(),
      cc: t.Optional(t.String({ maxLength: 2 })),
    }),
    detail: {
      tags: ['OSM'],
      summary: 'Search brands in the Name Suggestion Index',
      description:
        'Returns chains matching a name for the preset\'s primary tag, with their canonical tags and logo.',
    },
  },
)

/**
 * GET /osm/tags/suggest — Key suggestions, or value suggestions for a key.
 */
publicApi.get(
  '/tags/suggest',
  ({ query }) => ({
    results: query.key
      ? suggestValues(query.key, query.q ?? '')
      : suggestKeys(query.q ?? ''),
  }),
  {
    query: t.Object({
      q: t.Optional(t.String()),
      key: t.Optional(t.String()),
    }),
    detail: {
      tags: ['OSM'],
      summary: 'Suggest tag keys and values',
      description:
        "Suggestions come from the tagging schema's own taginfo export — the documented keys and values, not live taginfo.io usage.",
    },
  },
)

/**
 * GET /osm/config — Which OSM server edits will be written to.
 */
publicApi.get(
  '/config',
  ({ status }) => {
    try {
      const config = getOsmConfig()
      return { server: config.server, serverUrl: config.serverUrl }
    } catch {
      return status(503, { message: 'OpenStreetMap integration is not configured' })
    }
  },
  {
    detail: {
      tags: ['OSM'],
      summary: 'Get the configured OSM server',
    },
  },
)

const authedApi = new Elysia({ prefix: '/osm' }).use(i18nPlugin).use(requireAuth)

/**
 * POST /osm/edits — Submit a quick edit as a complete changeset.
 */
authedApi.post(
  '/edits',
  async ({ user, body, status }) => {
    try {
      const result = await submitEdit(user.id, body)
      if (body.webPlaceId) await resolveWebPlace(body.webPlaceId, 'added').catch((error) => logError('Failed to resolve a web place', error))
      return result
    } catch (error: any) {
      if (error instanceof OsmEditError) {
        return status(editErrorStatus(error), {
          message: error.message,
          code: error.code,
          live: error.live,
        })
      }
      logError('OSM edit submission failed', error)
      return status(502, { message: 'Failed to submit edit to OpenStreetMap' })
    }
  },
  {
    body: t.Object({
      comment: t.String({ minLength: 1, maxLength: 255 }),
      action: t.Union([t.Literal('create'), t.Literal('modify')]),
      element: t.Object({
        type: OSM_ELEMENT_TYPE,
        id: t.Optional(t.Number()),
        version: t.Optional(t.Number()),
        lat: t.Optional(t.Number({ minimum: -90, maximum: 90 })),
        lon: t.Optional(t.Number({ minimum: -180, maximum: 180 })),
        tags: t.Record(t.String(), t.String()),
      }),
      webPlaceId: t.Optional(t.String({ description: 'The place found on the web this edit adds, so it gets no automatic note' })),
    }),
    detail: {
      tags: ['OSM'],
      summary: 'Submit a quick edit to OpenStreetMap',
      description:
        "Creates a changeset, uploads the change, and closes the changeset using the user's connected OSM account. With `webPlaceId`, the place found on the web is marked added, so it won't get an automatic note when its listing expires.",
    },
  },
)

/**
 * GET /osm/edits — The user's pending quick edits, optionally for one element.
 */
authedApi.get(
  '/edits',
  async ({ user, query }) => {
    const element =
      query.osmType && query.osmId
        ? { type: query.osmType, id: query.osmId }
        : undefined
    return { edits: await getPendingEdits(user.id, element) }
  },
  {
    query: t.Object({
      osmType: t.Optional(t.String()),
      osmId: t.Optional(t.String()),
    }),
    detail: {
      tags: ['OSM'],
      summary: "List the user's pending quick edits",
    },
  },
)

/**
 * GET /osm/edits/history — Every quick edit the user has submitted.
 */
authedApi.get(
  '/edits/history',
  async ({ user }) => ({ edits: await getEditHistory(user.id) }),
  {
    detail: {
      tags: ['OSM'],
      summary: "List all of the user's quick edits",
      description:
        'Pending and resolved edits alike, newest first. Used by data export.',
    },
  },
)

export default new Elysia().use(publicApi).use(authedApi)
