import { splitStreet } from './business-tags'
import type { SiteBusiness } from './schema-org'
import { normalizeName } from './name-match'

/** "215 Union St, Brooklyn, NY 11231" as the site's address shape. */
export function userAddress(line: string): NonNullable<SiteBusiness['address']> {
  const [street, ...rest] = line.split(',').map((part) => part.trim()).filter(Boolean)
  const postcode = rest.find((part) => /^\d{5}(?:-\d{4})?$/.test(part))
  const region = rest.find((part) => /^[A-Z]{2}(?:\s+\d{5})?$/.test(part))
  return {
    street,
    locality: rest.find((part) => part !== postcode && part !== region),
    region: region?.slice(0, 2),
    postalCode: postcode ?? region?.match(/\d{5}/)?.[0],
  }
}

/** True when the location read is in the area the search names after a comma, "Joe Coffee, Upper West Side". */
export function inArea(business: SiteBusiness, query: string): boolean {
  if (!business.address?.street || !splitStreet(business.address.street)['addr:housenumber']) return false
  const area = normalizeName(query.split(',').slice(1).join(' '))
  if (!area) return true
  const where = ` ${normalizeName([business.branch, business.address.street, business.address.locality, business.address.region].join(' '))} `
  return area.split(' ').every((word) => where.includes(` ${word} `))
}
