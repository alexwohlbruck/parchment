import { closestNamesake, sharedTags } from '../../lib/web-place/namesake'
import { addressMatch, geocodedAddress } from '../../lib/web-place/address-geocode'
import { userAddress } from '../../lib/web-place/user-address'
import { buildingAround, mappedStoreys, streetParts, suiteFloor } from '../../lib/web-place/address-unit'
import { fetchWikidataClaims } from '../integrations/wikidata/wikidata.service'
import { containingAreas } from '../place/arrival-points.service'
import { siteName } from '../../lib/web-place/site-name'
import { createHash } from 'node:crypto'
import { distance } from '@turf/turf'
import { SOURCE } from '../../constants/sources'
import { MemoCache } from '../../lib/memo-cache'
import { matchTags } from '../../lib/osm/osm-presets'
import { type SiteBusiness } from '../../lib/web-place/schema-org'
import { addressLine, businessTags, categoryTags, notYetOpenTags } from '../../lib/web-place/business-tags'
import { typedName } from '../../lib/web-place/name-match'
import { hostOf, isListingSite, socialPage } from '../../lib/web-place/listing-site'
import { OverpassAdapter } from '../integrations/overpass/overpass-adapter'
import { isVacantAddress, replacementTags, sameAddress } from '../../lib/web-place/address-match'
import { forwardGeocode, reverseGeocode } from '../search/geocoding.service'
import { lookupPlacesByNameAndLocation } from '../place/place-lookup.service'
import { DEFAULT_LANGUAGE, type Language } from '../../lib/i18n/i18n.types'
import { translate } from '../../lib/i18n/translate'
import { unmappedNoteText } from '../../lib/web-place/unmapped-note'
import type { LanguageModelCapability } from '../../types/language-model.types'
import type { Place, PlaceDraft, WebPlaceLookup } from '../../types/place.types'
import type { LatLng } from '../../types/ask.types'
import { SITE_TOKENS, readSite } from './site-reader.service'
import { BUSINESS_KEYS } from '../../lib/web-place/preset-schema'

/** How far from where the user is looking a namesake still counts as the place they mean. */
const MAX_DISTANCE_KM = 60

/** A mapped place this close with the same name is the one the site describes. */
const SAME_PLACE_M = 300

/** How far away the business's other locations are looked for, to map this one like them. */
const SAME_BUSINESS_M = 50_000

/** How far from the geocoded point an element with the same address can be. */
const SAME_ADDRESS_M = 60

export class WebPlaceError extends Error {}

const webPlaces = new MemoCache<Place | null>({
  max: 500,
  ttlMs: 24 * 60 * 60_000,
  keep: (place) => place !== null,
})

/** A place found on the web earlier, while it is still remembered. */
export function getWebPlace(id: string): Promise<Place | null> {
  return webPlaces.get(id, async () => null)
}

/** A stage of a lookup, as it starts or learns more, so a caller can show the work. */
export type WebPlaceStage = 'site' | 'read' | 'classify' | 'images' | 'fields' | 'locate' | 'map'

export interface WebPlaceOptions {
  near: LatLng
  progress?: (stage: WebPlaceStage, detail?: string) => void
  /** The place as read so far, without a location until the address is placed; null when that site fell through. */
  draft?: (place: PlaceDraft | null) => void
  /** The business's own site, when the caller already knows it. */
  website?: string
  /** A street address the user gave, which stands in for one the site doesn't state. */
  address?: string
  model?: LanguageModelCapability
  language?: Language
  signal?: AbortSignal
}

/**
 * Find a business the map doesn't have from its own website: the web only
 * points at the site, and everything shown or offered to OSM comes from it.
 */
export async function findPlaceOnWeb(query: string, options: WebPlaceOptions): Promise<WebPlaceLookup> {
  const located = options.website
    ? { websites: [options.website], corroboratedBy: [] }
    : await findOfficialSites(query, options)
  if (!located) return { status: 'not-found', reason: "Couldn't find a website for it." }
  let first: WebPlaceLookup | undefined
  for (const website of located.websites) {
    const lookup = await lookUpSite(website, query, located.corroboratedBy, options)
    if (lookup.status !== 'not-found') return lookup
    options.draft?.(null)
    first ??= lookup
  }
  return first!
}

async function lookUpSite(
  website: string,
  query: string,
  corroboratedBy: string[],
  options: WebPlaceOptions,
): Promise<WebPlaceLookup> {
  if (isListingSite(website)) {
    return { status: 'not-found', reason: 'Only review and delivery sites list it.' }
  }

  // "Frenchette, New York" names the business before the comma.
  const name = query.split(',')[0].trim()
  const isNamed = (business: SiteBusiness, names: string[]) =>
    typedName(name, business.name) || names.some((candidate) => typedName(name, candidate))
  const draft = (business: SiteBusiness, url: string, center?: LatLng) =>
    options.draft?.(draftPlace(business, url, center, options))
  const site = await readSite(website, query, options, (business, url, names) => {
    if (!isListingSite(url) && !business.closed && isNamed(business, names)) {
      draft({ ...business, name: siteName(names, business.name, name) }, url)
    }
  })
  if (!site) return { status: 'not-found', reason: `${hostOf(website)} doesn't list an address.` }
  const { url } = site
  let { business } = site
  if (isListingSite(url)) {
    return { status: 'not-found', reason: 'Only review and delivery sites list it.' }
  }
  if (business.closed) return { status: 'not-found', reason: 'Its website says it has closed.' }
  if (!isNamed(business, site.names)) {
    return { status: 'not-found', reason: `${hostOf(url)} is for a different place, ${business.name}.` }
  }
  business = { ...business, name: siteName(site.names, business.name, name) }
  if (options.address) business = { ...business, address: userAddress(options.address), addressFrom: 'you' }
  if (!business.address?.street) {
    return { status: 'not-found', reason: `${hostOf(url)} doesn't list a street address.` }
  }

  draft(business, url)
  const from = business.addressFrom && ADDRESS_FROM[business.addressFrom]
  options.progress?.('locate', [addressLine(business.address), from].filter(Boolean).join(' · '))
  const geocoded = await geocodeAddress(business, options.near)
  if (geocoded) business = { ...business, address: geocodedAddress(business.address, geocoded.match) }
  const center = geocoded?.center ?? business.geo
  if (!center) return { status: 'not-found', reason: "Couldn't find that address on the map." }
  const km = distance([options.near.lng, options.near.lat], [center.lng, center.lat], { units: 'kilometers' })
  if (km > MAX_DISTANCE_KM) {
    return { status: 'not-found', reason: `${business.name} is ${Math.round(km)} km away.` }
  }
  draft(business, url, center)

  options.progress?.('map', business.name)
  const namesakes = await namesakesNear(business.name, center, SAME_BUSINESS_M, options)
  const mapped = closestNamesake(namesakes, business.name, center, SAME_PLACE_M)
  if (mapped) {
    options.draft?.(mapped)
    return { status: 'mapped', place: mapped }
  }

  const [vacant, storeys] = await Promise.all([vacantAddress(business, center), suiteStoreys(business, center)])
  const canonical = sharedTags(namesakes, business.name, url)
  business = { ...business, ...(storeys && { storeys }), ...(canonical && { canonical }) }
  const place = webPlace(business, socialPage(url) ?? siteRoot(url), center, options.language, vacant)
  await webPlaces.get(place.externalIds[SOURCE.WEB], async () => place)
  options.draft?.(place)
  return { status: 'found', place, corroboratedBy }
}

const SITE_BRIEF =
  "Find this business's own pages. Reply with only URLs, one per line: its official website first, then its own Facebook page and Instagram profile if it has them. A place after a comma is where the business is. \"Searched from\" is only where the person is: when several businesses share the name, pick the one nearest there, but the business can be anywhere in that region. Reply NONE only if you can't find the business at all. Never a directory, map, review, booking or delivery page."

/** The business's website and its own social pages, each tried in turn. */
const MAX_SITES = 3

async function findOfficialSites(query: string, { model, near, signal, progress }: WebPlaceOptions) {
  if (!model) throw new WebPlaceError('Web search is not available here. Pass the business website instead.')
  const area = query.includes(',') ? undefined : await areaName(near)
  progress?.('site', area ? `${query}, near ${area}` : query)
  const { message, citations = [] } = await model.complete({
    messages: [
      { role: 'system', content: SITE_BRIEF },
      { role: 'user', content: area ? `${query}\nSearched from: ${area}` : query },
    ],
    webSearch: { maxResults: 5 },
    maxTokens: SITE_TOKENS,
    signal,
  })
  const websites = [
    ...new Set(
      [...(message.content ?? '').matchAll(/https?:\/\/[^\s"'<>)\]]+/g)].map(([url]) => url.replace(/[.,;]+$/, '')),
    ),
  ].slice(0, MAX_SITES)
  if (!websites.length) return null
  const hosts = new Set(websites.map(hostOf))
  const corroboratedBy = [...new Set(citations.map(({ url }) => hostOf(url)))].filter(
    (other): other is string => !!other && !hosts.has(other),
  )
  return { websites, corroboratedBy }
}

/** "Brooklyn, NY", or a postcode where nearby addresses name no town, so a bare business name finds the local one. */
async function areaName({ lat, lng }: LatLng): Promise<string | undefined> {
  try {
    const addresses = (await reverseGeocode(lat, lng)).results.map((place) => place.address?.value)
    const town = addresses.find((address) => address?.locality)
    if (town) return [town.locality, town.region].filter(Boolean).join(', ')
    return addresses.find((address) => address?.postalCode)?.postalCode
  } catch {
    return undefined
  }
}

const ADDRESS_FROM = { image: 'from a photo on its website', you: 'the address you gave' } as const

/** A place for the business as read so far, placed only once its address is. */
function draftPlace(business: SiteBusiness, url: string, center: LatLng | undefined, options: WebPlaceOptions): PlaceDraft {
  const { geometry, ...place } = webPlace(business, socialPage(url) ?? siteRoot(url), center ?? options.near, options.language)
  return center ? { ...place, geometry } : place
}

async function geocodeAddress(business: SiteBusiness, near: LatLng): Promise<{ center: LatLng; match: Place } | undefined> {
  const line = addressLine(business.address)
  if (!line) return undefined
  try {
    const { lat, lng } = business.geo ?? near
    const { results } = await forwardGeocode(line, lat, lng, (found) => !!addressMatch(found, business))
    const match = addressMatch(results, business)
    return match && { center: match.geometry.value.center, match }
  } catch {
    return undefined
  }
}

/** Wikidata's "number of floors above ground". */
const FLOORS_ABOVE_GROUND = 'P1101'

/** The storeys of the building at the address, looked up only when a suite number is all that says the floor. */
async function suiteStoreys(business: SiteBusiness, center: LatLng): Promise<number | undefined> {
  const { unit, floor } = streetParts(business.address?.street ?? '')
  if (floor || business.tags?.['addr:floor'] || !suiteFloor(unit)) return undefined
  try {
    const building = buildingAround(await containingAreas(center.lat, center.lng))
    if (!building) return undefined
    const mapped = mappedStoreys(building)
    if (mapped || !building.wikidata) return mapped
    const claims = await fetchWikidataClaims(building.wikidata, [FLOORS_ABOVE_GROUND])
    return Number(claims?.[FLOORS_ABOVE_GROUND]?.[0]?.mainsnak?.datavalue?.value?.amount) || undefined
  } catch {
    return undefined
  }
}

/** A node or way at the business's address with no business on it now, nodes first, then nearest. */
async function vacantAddress(business: SiteBusiness, center: LatLng): Promise<VacantElement | undefined> {
  const street = business.address?.street
  if (!street) return undefined
  try {
    const { results } = await reverseGeocode(center.lat, center.lng)
    const metres = (place: Place) =>
      distance([center.lng, center.lat], [place.geometry.value.center.lng, place.geometry.value.center.lat], { units: 'meters' })
    return results
      .flatMap((place): (VacantElement & { metres: number })[] => {
        const [type, id] = (place.externalIds?.[SOURCE.OSM] ?? '').split('/')
        const tags = place.tags ?? {}
        if ((type !== 'node' && type !== 'way') || !Number(id) || !place.geometry?.value?.center) return []
        if (!sameAddress(tags, street) || !isVacantAddress(tags) || metres(place) > SAME_ADDRESS_M) return []
        return [{ type, id: Number(id), tags, metres: metres(place) }]
      })
      .sort((a, b) => Number(a.type !== 'node') - Number(b.type !== 'node') || a.metres - b.metres)[0]
  } catch {
    return undefined
  }
}

interface VacantElement {
  type: 'node' | 'way'
  id: number
  tags: Record<string, string>
}

function formerName(tags: Record<string, string>): string | undefined {
  return tags.old_name ?? tags['disused:name'] ?? tags['was:name']
}

/** A mapped place nearby with the same name, so the site describes something OSM already has. */
export async function mappedNamesake(name: string, center: LatLng, options: WebPlaceOptions): Promise<Place | undefined> {
  return closestNamesake(await namesakesNear(name, center, SAME_PLACE_M, options), name, center, SAME_PLACE_M)
}

function namesakesNear(name: string, center: LatLng, radius: number, options: WebPlaceOptions): Promise<Place[]> {
  return lookupPlacesByNameAndLocation(name, center, {
    radius,
    onlySources: [SOURCE.OSM],
    language: options.language,
    signal: options.signal,
  })
}

function siteRoot(url: string): string {
  const { origin } = new URL(url)
  return `${origin}/`
}

const adapter = new OverpassAdapter()

/** The place as its site describes it, built from the tags a mapper would add. */
export function webPlace(
  business: SiteBusiness,
  website: string,
  center: LatLng,
  language?: Language,
  vacant?: VacantElement,
): Place {
  const tags = businessTags(business, website)
  const osmTags = business.opensSoon ? notYetOpenTags(tags) : tags
  const id = createHash('sha256').update(`${website}|${business.name}`).digest('hex').slice(0, 16)
  const place = attributeTo(
    adapter.placeInfo.adaptPlaceDetails(
      { type: 'node', id: 0, lat: center.lat, lon: center.lng, tags },
      `${SOURCE.WEB}/${id}`,
      language,
    ),
    SOURCE.WEB,
  )
  const site = hostOf(website) ?? website
  const unmapped = {
    tags: vacant ? replacementTags(vacant.tags, osmTags) : osmTags,
    ...(business.opensSoon && { opensSoon: true }),
    ...(vacant && { replaces: { type: vacant.type, id: vacant.id, formerName: formerName(vacant.tags) } }),
    presetId: presetOf(business, tags),
  }
  return {
    ...place,
    externalIds: { [SOURCE.WEB]: id },
    tags,
    sources: [{ id: SOURCE.WEB, name: site, url: website }],
    unmapped: { ...unmapped, noteText: unmappedNoteText(business.name, site, unmapped, translate(language ?? DEFAULT_LANGUAGE)) },
  }
}

/** The preset the site's reading picked, unless the chain or its other locations put it in another category. */
function presetOf(business: SiteBusiness, tags: Record<string, string>): string | null {
  const category = categoryTags(business)
  const kept = category && Object.entries(category).every(([key, value]) => tags[key] === value)
  if (kept && business.preset) return business.preset
  return Object.keys(tags).some((key) => BUSINESS_KEYS.has(key)) ? (matchTags(tags, 'point')?.preset.id ?? null) : null
}

/** Credits every field the OSM adapter filled to another source. */
function attributeTo<T>(value: T, sourceId: string): T {
  if (Array.isArray(value)) return value.map((item) => attributeTo(item, sourceId)) as T
  if (!value || typeof value !== 'object') return value
  return Object.fromEntries(
    Object.entries(value).map(([key, inner]) => [
      key,
      key === 'sourceId' && inner === SOURCE.OSM ? sourceId : attributeTo(inner, sourceId),
    ]),
  ) as T
}
