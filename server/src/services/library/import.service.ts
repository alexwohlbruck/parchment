import { logError } from '../../lib/logger'
import { IntegrationCapabilityId, IntegrationId } from '../../types/integration.types'
import type { Language } from '../../lib/i18n'
import type { LatLng } from '../../types/ask.types'
import type { Place } from '../../types/place.types'
import type {
  ImportCandidate,
  ImportedPlace,
  ImportStatus,
  ResolvedCandidate,
} from '../../types/library-import.types'
import { integrationManager } from '../integrations'
import { mappedNamesake } from '../web-place.service'
import { lookupPlacesByNameAndLocation } from '../place.service'
import { SOURCE } from '../../lib/constants'
import { sameName } from '../../lib/web-place/site-page'
import { distance } from '@turf/turf'
import { noteUnmappedPlace, type UnmappedNoteOutcome } from '../unmapped-notes.service'
import { AppleGuideError, isAppleGuideHost, readGuidePage } from '../../lib/library-import/apple-guide'

interface Located {
  name: string
  center: LatLng
  address: string | null
  externalIds: Record<string, string>
}

const CONCURRENCY = 6
const GOOGLE_BIAS_RADIUS_M = 50_000
const GUESS_RADIUS_M = 50_000

async function mapPooled<T, R>(items: T[], fn: (item: T, index: number) => Promise<R>): Promise<R[]> {
  const results = new Array<R>(items.length)
  let next = 0
  async function worker() {
    while (next < items.length) {
      const index = next++
      results[index] = await fn(items[index], index)
    }
  }
  await Promise.all(Array.from({ length: Math.min(CONCURRENCY, items.length) }, worker))
  return results
}

/** The `cid` in a Google Maps link such as `https://maps.google.com/?cid=123`. */
export function cidOfMapsUrl(url: string | undefined): string | null {
  if (!url) return null
  try {
    return new URL(url).searchParams.get('cid')
  } catch {
    return null
  }
}

export function centroid(points: LatLng[]): LatLng | null {
  if (points.length === 0) return null
  const sum = points.reduce((acc, p) => ({ lat: acc.lat + p.lat, lng: acc.lng + p.lng }), { lat: 0, lng: 0 })
  return { lat: sum.lat / points.length, lng: sum.lng / points.length }
}

function coordsId({ lat, lng }: LatLng): string {
  return `${lat.toFixed(6)}/${lng.toFixed(6)}`
}

function googleSearch() {
  const record = integrationManager
    .getConfiguredIntegrationsByCapability(IntegrationCapabilityId.SEARCH)
    .find((integration) => integration.integrationId === IntegrationId.GOOGLE_MAPS)
  return record ? integrationManager.getCachedIntegrationInstance(record)?.capabilities.search : undefined
}

/** Finds a Google place by name near `bias`, accepting only the result whose cid matches. */
async function locateByGoogleCid(candidate: ImportCandidate, bias: LatLng | null, language?: Language): Promise<Located | null> {
  const search = googleSearch()
  if (!search) return null
  const results: Place[] = await search
    .searchPlaces(candidate.name, bias?.lat, bias?.lng, { limit: 5, radius: GOOGLE_BIAS_RADIUS_M, language })
    .catch((error: unknown) => {
      logError('Google lookup for an imported place failed', error)
      return []
    })
  const match = results.find((place) => place.sources?.some((source) => cidOfMapsUrl(source.url) === candidate.googleCid))
  const center = match?.geometry?.value?.center
  if (!match || !center) return null
  return {
    name: candidate.name,
    center,
    address: match.address?.value?.formatted ?? candidate.address ?? null,
    externalIds: match.externalIds ?? {},
  }
}

function locateByCoordinates(candidate: ImportCandidate): Located | null {
  if (candidate.lat == null || candidate.lng == null) return null
  return { name: candidate.name, center: { lat: candidate.lat, lng: candidate.lng }, address: candidate.address ?? null, externalIds: {} }
}

function osmPlace(osm: Place, center: LatLng, extra: Located | null): ImportedPlace {
  return {
    externalIds: { ...extra?.externalIds, ...osm.externalIds },
    name: osm.name.value ?? extra?.name ?? '',
    address: osm.address?.value?.formatted ?? extra?.address ?? null,
    lat: center.lat,
    lng: center.lng,
    icon: osm.icon?.icon,
    iconPack: osm.icon?.iconPack,
    category: osm.icon?.category,
  }
}

/** The OSM place at the spot, when one nearby has the same name; otherwise the point as the other app had it. */
async function matchToOsm(located: Located, language?: Language): Promise<{ status: ImportStatus; place: ImportedPlace }> {
  const osm = await mappedNamesake(located.name, located.center, { near: located.center, language }).catch(() => undefined)
  const osmCenter = osm?.geometry?.value?.center
  if (osm && osmCenter) return { status: 'matched', place: osmPlace(osm, osmCenter, located) }
  const externalIds = Object.keys(located.externalIds).length ? located.externalIds : { coords: coordsId(located.center) }
  return {
    status: 'located',
    place: { externalIds, name: located.name, address: located.address, lat: located.center.lat, lng: located.center.lng },
  }
}

/** The closest OSM place to `bias` with exactly this name, for an entry with no location of its own. */
async function guessByName(name: string, bias: LatLng, language?: Language): Promise<ImportedPlace | null> {
  const results = await lookupPlacesByNameAndLocation(name, bias, { radius: GUESS_RADIUS_M, language })
  const named = results.flatMap((place) => {
    const center = place.geometry?.value?.center
    return place.externalIds?.[SOURCE.OSM] && place.name.value && sameName(place.name.value, name) && center
      ? [{ place, center, meters: distance([bias.lng, bias.lat], [center.lng, center.lat], { units: 'meters' }) }]
      : []
  })
  const closest = named.sort((a, b) => a.meters - b.meters)[0]
  return closest && closest.meters <= GUESS_RADIUS_M ? osmPlace(closest.place, closest.center, null) : null
}

/**
 * Places each candidate and matches it to OSM. Places with coordinates go
 * first, so their midpoint can steer the name searches for those without.
 */
export async function resolveCandidates(
  candidates: ImportCandidate[],
  options: { near?: LatLng; language?: Language } = {},
): Promise<ResolvedCandidate[]> {
  const { language } = options
  const direct = candidates.map(locateByCoordinates)
  const bias = centroid(direct.flatMap((located) => (located ? [located.center] : []))) ?? options.near ?? null
  return mapPooled(candidates, async (candidate, index): Promise<ResolvedCandidate> => {
    const located =
      direct[index] ?? (candidate.googleCid ? await locateByGoogleCid(candidate, bias, language) : null)
    if (located) return { key: candidate.key, ...(await matchToOsm(located, language)) }
    const guess = bias && candidate.name ? await guessByName(candidate.name, bias, language) : null
    return { key: candidate.key, status: guess ? 'guessed' : 'missing', place: guess }
  })
}

/** The most places one guide import looks up, to bound what a single link can cost. */
export const MAX_GUIDE_PLACES = 300

export class GuideLinkError extends Error {}

const GUIDE_FETCH_TIMEOUT_MS = 15_000
// Apple serves the guide's data only to browsers.
const BROWSER_USER_AGENT =
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15'

/** The guide's web page, following short links only while they stay on Apple's hosts. */
async function fetchGuidePage(link: URL): Promise<string> {
  let url = link
  for (let hop = 0; hop < 4; hop++) {
    const response = await fetch(url, {
      redirect: 'manual',
      headers: { 'User-Agent': BROWSER_USER_AGENT, 'Accept-Language': 'en' },
      signal: AbortSignal.timeout(GUIDE_FETCH_TIMEOUT_MS),
    })
    const location = response.headers.get('location')
    if (response.status >= 300 && response.status < 400 && location) {
      url = new URL(location, url)
      if (!isAppleGuideHost(url)) throw new GuideLinkError('Redirected away from Apple')
      continue
    }
    if (!response.ok) throw new GuideLinkError(`Apple answered ${response.status}`)
    return response.text()
  }
  throw new GuideLinkError('Too many redirects')
}

/** Reads a shared Apple Maps guide and matches every place in it to OSM. */
export async function resolveAppleGuide(
  link: string,
  options: { language?: Language } = {},
): Promise<{ name: string | null; places: ResolvedCandidate[] }> {
  let url: URL
  try {
    url = new URL(link.trim())
  } catch {
    throw new GuideLinkError('Not a link')
  }
  if (!isAppleGuideHost(url)) throw new GuideLinkError('Not an Apple Maps link')
  let guide
  try {
    guide = readGuidePage(await fetchGuidePage(url))
  } catch (error) {
    if (error instanceof AppleGuideError) throw new GuideLinkError(error.message)
    throw error
  }
  const candidates: ImportCandidate[] = guide.places
    .slice(0, MAX_GUIDE_PLACES)
    .map(({ muid, name, lat, lng, address }) => ({ key: muid, name, lat, lng, address: address ?? undefined }))
  return { name: guide.name, places: await resolveCandidates(candidates, options) }
}

export type ImportNoteOutcome = UnmappedNoteOutcome | 'failed'

/** Leaves a note for each place the user chose, one at a time to stay polite to the OSM API. */
export async function noteImportedPlaces(
  places: { name: string; lat: number; lng: number }[],
  userId: string,
  noteText: (name: string) => string,
): Promise<ImportNoteOutcome[]> {
  const outcomes: ImportNoteOutcome[] = []
  for (const place of places) {
    const result = await noteUnmappedPlace({
      name: place.name,
      center: { lat: place.lat, lng: place.lng },
      text: noteText(place.name),
      userId,
    }).catch((error: unknown) => {
      logError('Failed to leave a note for an imported place', error)
      return { outcome: 'failed' as const }
    })
    outcomes.push(result.outcome)
    if (result.outcome === 'no-account') {
      outcomes.push(...places.slice(outcomes.length).map(() => 'no-account' as const))
      break
    }
  }
  return outcomes
}
