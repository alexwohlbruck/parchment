import { closestNamesake } from '../../lib/web-place/namesake'
import { addressMatch, geocodedAddress } from '../../lib/web-place/address-geocode'
import { userAddress } from '../../lib/web-place/user-address'
import { siteName } from '../../lib/web-place/site-name'
import axios from 'axios'
import sharp from 'sharp'
import { createHash } from 'node:crypto'
import { distance } from '@turf/turf'
import { SOURCE } from '../../constants/sources'
import { MemoCache } from '../../lib/memo-cache'
import { matchTags } from '../../lib/osm/osm-presets'
import { type SiteBusiness } from '../../lib/web-place/schema-org'
import { addressLine, businessTags, hasCategory, notYetOpenTags } from '../../lib/web-place/business-tags'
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
import { SITE_TOKENS, readPress, readSite } from './site-reader.service'

/** How far from where the user is looking a namesake still counts as the place they mean. */
const MAX_DISTANCE_KM = 60

/** A mapped place this close with the same name is the one the site describes. */
const SAME_PLACE_M = 300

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

type OfficialSites = { websites: string[]; corroboratedBy: string[] } | null

/** A follow-up that adds an address to the same lookup reuses the sites already found. */
const officialSites = new MemoCache<OfficialSites>({
  max: 500,
  ttlMs: 6 * 60 * 60_000,
  keep: (sites) => sites !== null,
})

/** Articles giving a business's address, so each site tried for it doesn't search again. */
const pressReports = new MemoCache<Awaited<ReturnType<typeof readPress>>>({
  max: 500,
  ttlMs: 6 * 60 * 60_000,
  keep: (report) => report !== null,
})

/** A stage of a lookup, as it starts or learns more, so a caller can show the work. */
export type WebPlaceStage = 'site' | 'read' | 'press' | 'classify' | 'images' | 'fields' | 'locate' | 'map'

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
    : await officialSites.get(`${query}|${options.near.lat.toFixed(2)},${options.near.lng.toFixed(2)}`, () =>
        findOfficialSites(query, options),
      )
  if (!located) return { status: 'not-found', reason: "Couldn't find a website for it." }
  // Articles are searched alongside the site, so a site with no address doesn't wait for them at the end.
  const press = options.address ? undefined : pressReport(query, { ...options, progress: undefined })
  press?.catch(() => null)
  let first: WebPlaceLookup | undefined
  let unplaced: Extract<WebPlaceLookup, { status: 'unplaced' }> | undefined
  // Listing sites are only ever turned away, so a real site's reason is the one worth giving.
  const websites = [...located.websites.filter((url) => !isListingSite(url)), ...located.websites.filter(isListingSite)]
  for (const website of websites) {
    const lookup = await lookUpSite(website, query, located.corroboratedBy, options, press)
    if (lookup.status === 'found' || lookup.status === 'mapped') return lookup
    if (lookup.status === 'unplaced') unplaced ??= lookup
    else first ??= lookup
    options.draft?.(null)
  }
  if (unplaced) options.draft?.(unplaced.place)
  return unplaced ?? first!
}

function pressReport(query: string, options: WebPlaceOptions) {
  return pressReports.get(`${query}|${options.near.lat.toFixed(2)},${options.near.lng.toFixed(2)}`, () =>
    readPress(query, options),
  )
}

async function lookUpSite(
  website: string,
  query: string,
  corroboratedBy: string[],
  options: WebPlaceOptions,
  press?: ReturnType<typeof pressReport>,
): Promise<WebPlaceLookup> {
  // A listing site's name for the business is all it gives, so it only stands in when the user gave the address.
  if (isListingSite(website) && !options.address) {
    return { status: 'not-found', reason: 'Only review and delivery sites list it.' }
  }

  // "Frenchette, New York" names the business before the comma.
  const name = query.split(',')[0].trim()
  const isNamed = (business: SiteBusiness, names: string[]) =>
    typedName(name, business.name) || names.some((candidate) => typedName(name, candidate))
  const draft = (business: SiteBusiness, url: string, center?: LatLng) =>
    options.draft?.(draftPlace(business, pageLink(url), center, options))
  const listing = isListingSite(website)
  const site = listing
    ? null
    : await readSite(website, query, options, (business, url, names) => {
        if (!isListingSite(url) && !business.closed && isNamed(business, names)) {
          draft({ ...business, name: siteName(names, business.name, name) }, url)
        }
      })
  const url = site?.url ?? website
  if (isListingSite(url) && !options.address) {
    return { status: 'not-found', reason: 'Only review and delivery sites list it.' }
  }
  let business = site?.business
  if (business) {
    if (business.closed) return { status: 'not-found', reason: 'Its website says it has closed.' }
    if (!isNamed(business, site!.names)) {
      return { status: 'not-found', reason: `${hostOf(url)} is for a different place, ${business.name}.` }
    }
    business = { ...business, name: siteName(site!.names, business.name, name) }
  }
  let reportedBy: string | undefined
  if (options.address) {
    business = { ...(business ?? { name, types: [] }), address: userAddress(options.address), addressFrom: 'you' }
  } else if (!business?.address?.street) {
    options.progress?.('press', query)
    const report = await (press ?? pressReport(query, options)).catch(() => null)
    if (report) {
      reportedBy = hostOf(report.url)
      options.progress?.('press', reportedBy)
      business = {
        ...(business ?? { name, types: [] }),
        address: report.business.address,
        addressFrom: 'press',
        preset: business?.preset ?? report.business.preset,
      }
    }
  }
  if (!business) return { status: 'not-found', reason: unreadReason(website, !!site) }
  const link = pageLink(url)
  const unplaced = (reason: string): WebPlaceLookup => ({
    status: 'unplaced',
    place: draftPlace(business!, link, undefined, options),
    reason,
  })
  if (!business.address?.street) {
    return unplaced(`Neither ${hostOf(url)} nor articles about it give a street address.`)
  }

  draft(business, url)
  const from = reportedBy ? `from ${reportedBy}` : business.addressFrom && ADDRESS_FROM[business.addressFrom as keyof typeof ADDRESS_FROM]
  options.progress?.('locate', [addressLine(business.address), from].filter(Boolean).join(' · '))
  const geocoded = await geocodeAddress(business, options.near)
  if (geocoded) business = { ...business, address: geocodedAddress(business.address, geocoded.match) }
  const center = geocoded?.center ?? business.geo
  if (!center) return unplaced(`Couldn't find ${addressLine(business.address)} on the map.`)
  const km = distance([options.near.lng, options.near.lat], [center.lng, center.lat], { units: 'kilometers' })
  if (km > MAX_DISTANCE_KM) {
    return { status: 'not-found', reason: `${business.name} is ${Math.round(km)} km away.` }
  }
  draft(business, url, center)

  options.progress?.('map', business.name)
  const mapped = await mappedNamesake(business.name, center, options)
  if (mapped) {
    options.draft?.(mapped)
    return { status: 'mapped', place: mapped }
  }

  const vacant = await vacantAddress(business, center)
  const place = webPlace(business, link, center, options.language, vacant)
  await webPlaces.get(place.externalIds[SOURCE.WEB], async () => place)
  options.draft?.(place)
  return { status: 'found', place, corroboratedBy: reportedBy ? [...new Set([reportedBy, ...corroboratedBy])] : corroboratedBy }
}

/** Why a page gave no business: a social site walls off visitors it doesn't trust, so ask for the address instead. */
function unreadReason(website: string, opened: boolean): string {
  const host = hostOf(website)
  if (!opened) {
    return socialPage(website)
      ? `${host} only shows the page to signed-in visitors, and no article about it gives a street address.`
      : `Couldn't open ${host}.`
  }
  return `${host} doesn't say enough about the business, and no article about it gives a street address.`
}

const SITE_BRIEF =
  "Find this business's own pages. Reply with only URLs, one per line: its official website first, then its own Facebook page and Instagram profile if it has them. A place after a comma is where the business is. \"Searched from\" is only where the person is: when several businesses share the name, pick the one nearest there, but the business can be anywhere in that region. Reply NONE only if you can't find the business at all. Never a directory, map, review, booking or delivery page."

/** The business's website and its own social pages, each tried in turn. */
const MAX_SITES = 3

async function findOfficialSites(query: string, { model, near, signal, progress }: WebPlaceOptions): Promise<OfficialSites> {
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
function draftPlace(business: SiteBusiness, link: string, center: LatLng | undefined, options: WebPlaceOptions): PlaceDraft {
  const { geometry, ...place } = webPlace(business, link, center ?? options.near, options.language)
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
  const results = await lookupPlacesByNameAndLocation(name, center, {
    radius: SAME_PLACE_M,
    onlySources: [SOURCE.OSM],
    language: options.language,
    signal: options.signal,
  })
  return closestNamesake(results, name, center, SAME_PLACE_M)
}

/** Where the place was found: a social profile or listing as it is, a website at its root. */
function pageLink(url: string): string {
  return socialPage(url) ?? (isListingSite(url) ? url : siteRoot(url))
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
    presetId: business.preset ?? (hasCategory(business) ? (matchTags(tags, 'point')?.preset.id ?? null) : null),
  }
  return {
    ...place,
    externalIds: { [SOURCE.WEB]: id },
    tags,
    sources: [{ id: SOURCE.WEB, name: site, url: website }],
    unmapped: { ...unmapped, noteText: unmappedNoteText(business.name, site, unmapped, translate(language ?? DEFAULT_LANGUAGE)) },
  }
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
