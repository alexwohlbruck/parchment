import { distance } from '@turf/turf'
import { SOURCE } from '../../constants/sources'
import type { LatLng } from '../../types/ask.types'
import type { Place } from '../../types/place.types'
import { getPlaceOsmTags, isSignpost } from '../place/place-tags'
import { nameMatch } from './name-match'
import { hostOf } from './listing-site'
import { BUSINESS_KEYS } from './preset-schema'

/**
 * The place named `name` within `maxMeters`. Exact names beat prefixed ones,
 * mapped places beat other sources (allowed only with `anySource`), the place
 * itself beats a board or stop named after it, and then the closest wins.
 */
export function closestNamesake(
  places: Place[],
  name: string,
  center: LatLng,
  maxMeters: number,
  { anySource = false }: { anySource?: boolean } = {},
): Place | undefined {
  const ranked = places.flatMap((place) => {
    const at = place.geometry?.value?.center
    const match = place.name.value ? nameMatch(place.name.value, name) : null
    const mapped = Boolean(place.externalIds?.[SOURCE.OSM])
    if (!match || !at || (!mapped && !anySource)) return []
    const meters = distance([center.lng, center.lat], [at.lng, at.lat], { units: 'meters' })
    const rank = [match === 'exact' ? 0 : 1, mapped ? 0 : 1, isSignpost(getPlaceOsmTags(place)) ? 1 : 0]
    return meters <= maxMeters ? [{ place, rank, meters }] : []
  })
  const byRank = (a: number[], b: number[]) => a.findIndex((value, i) => value !== b[i])
  return ranked.sort((a, b) => {
    const i = byRank(a.rank, b.rank)
    return i >= 0 ? a.rank[i] - b.rank[i] : a.meters - b.meters
  })[0]?.place
}

const SHARED_KEY = /^(?:name|brand|brand:wikidata|operator|operator:wikidata|operator:type|cuisine|healthcare:speciality)$/

/**
 * The tags the business's other mapped locations all carry alike: same name, and
 * either the same website or a brand, so a namesake elsewhere isn't taken for it.
 */
export function sharedTags(places: Place[], name: string, website: string): Record<string, string> | undefined {
  const host = hostOf(website)
  const others = places
    .filter((place) => place.externalIds?.[SOURCE.OSM] && place.name.value && nameMatch(place.name.value, name) === 'exact')
    .map(getPlaceOsmTags)
    .filter((tags) => tags['brand:wikidata'] || (host && [tags.website, tags['contact:website']].some((url) => url && hostOf(url) === host)))
  const [first, ...rest] = others
  if (!first) return undefined
  const shared = Object.entries(first).filter(
    ([key, value]) => (SHARED_KEY.test(key) || BUSINESS_KEYS.has(key)) && rest.every((tags) => tags[key] === value),
  )
  return shared.length ? Object.fromEntries(shared) : undefined
}
