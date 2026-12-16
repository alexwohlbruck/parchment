import { distance } from '@turf/turf'
import type { Place } from '../../types/place.types'
import { sameAddress } from './address-match'
import { splitStreet } from './business-tags'
import { streetParts } from './address-unit'
import type { SiteBusiness } from './schema-org'
import { siteCasing, titleCase } from './site-name'

const SITE_GEO_SLACK_KM = 2

/** The geocoded result for the business's own house on its own street, which site-authored coordinates often miss. */
export function addressMatch(results: Place[], business: SiteBusiness): Place | undefined {
  const street = business.address?.street
  if (!street) return undefined
  const match = results.find((place) =>
    [place.address?.value?.street1, place.name?.value].some((text) => text && sameAddress(splitStreet(text.trim()), street)),
  )
  const center = match?.geometry?.value?.center
  if (!center) return undefined
  const { geo } = business
  if (geo && distance([geo.lng, geo.lat], [center.lng, center.lat], { units: 'kilometers' }) > SITE_GEO_SLACK_KM) {
    return undefined
  }
  return match
}

/** The address as the geocoder spells the matched house, e.g. "215 UNION ST" off a logo as "215 Union Street". */
export function geocodedAddress(address: SiteBusiness['address'], match: Place): SiteBusiness['address'] {
  const found = match.address?.value
  const street = found?.street1 ?? match.name?.value
  if (!street || !splitStreet(street)['addr:housenumber']) return address
  const line = address?.street?.trim() ?? ''
  const unit = line.slice(streetParts(line).street.length)
  return {
    ...address,
    street: siteCasing(street, line) + unit,
    // The site's own city: New York's geocoder says "New York" where OSM writes "Brooklyn".
    locality: address?.locality ? titleCase(address.locality) : found?.locality,
    region: found?.region ?? address?.region,
    postalCode: found?.postalCode ?? address?.postalCode,
  }
}
