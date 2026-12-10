import type { MapLink } from '../../types/place.types'

export type { MapLink }

const GOOGLE_HOSTS = new Set(['maps.google.com', 'www.google.com', 'google.com', 'maps.app.goo.gl', 'goo.gl'])
const APPLE_HOSTS = new Set(['maps.apple.com', 'maps.apple'])
const SHORT_HOSTS = new Set(['maps.app.goo.gl', 'goo.gl'])

export function isMapLinkHost(host: string): boolean {
  const h = host.toLowerCase()
  return GOOGLE_HOSTS.has(h) || APPLE_HOSTS.has(h)
}

/** A short link that has to be followed to the full one before it can be read. */
export function isShortLink(url: URL): boolean {
  const host = url.hostname.toLowerCase()
  return host === 'maps.app.goo.gl' || (host === 'goo.gl' && url.pathname.startsWith('/maps'))
}

const COORD = /^\s*(?:loc:)?\s*(-?\d{1,2}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?)\s*$/

function coordinate(text: string | null | undefined): { lat: number; lng: number } | null {
  const match = text ? COORD.exec(text) : null
  if (!match) return null
  const lat = Number(match[1])
  const lng = Number(match[2])
  return Math.abs(lat) <= 90 && Math.abs(lng) <= 180 ? { lat, lng } : null
}

function decode(segment: string): string {
  try {
    return decodeURIComponent(segment.replace(/\+/g, ' ')).trim()
  } catch {
    return segment.trim()
  }
}

/** A place, a coordinate or a search text, as a link's parameter names it. */
function target(text: string | null | undefined, intent: MapLink['intent'], name?: string): MapLink | null {
  const value = text?.trim()
  if (!value) return null
  const point = coordinate(value)
  if (point) return { intent, ...point, ...(name ? { name } : {}) }
  return { intent, query: value, ...(name ? { name } : {}) }
}

function google(url: URL): MapLink | null {
  const params = url.searchParams
  const directions = params.get('daddr') ?? params.get('destination')
  if (directions) return target(directions, 'directions')
  const path = url.pathname
  // The place's own pin (`!3d<lat>!4d<lng>`) beats the viewport's centre (`@lat,lng`).
  const pin = /!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)/.exec(path + url.search)
  const viewport = /@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)/.exec(path)
  const place = /\/maps\/place\/([^/]+)/.exec(path)
  const name = place ? decode(place[1]) : undefined
  const dir = /\/maps\/dir\/(.+)$/.exec(path)
  if (dir) {
    const stops = dir[1].split('/').filter((s) => s && !s.startsWith('@') && !s.startsWith('data='))
    const last = stops.at(-1)
    if (last) return target(decode(last), 'directions')
  }
  const at = pin ?? viewport
  if (at) return { intent: 'place', lat: Number(at[1]), lng: Number(at[2]), ...(name && !coordinate(name) ? { name } : {}) }
  if (name) return target(name, 'place')
  return target(params.get('q') ?? params.get('query') ?? params.get('ll'), 'place')
}

function apple(url: URL): MapLink | null {
  const params = url.searchParams
  const directions = params.get('daddr') ?? params.get('destination')
  if (directions) return target(directions, 'directions')
  const name = params.get('name') ?? params.get('q') ?? undefined
  const point = coordinate(params.get('ll') ?? params.get('coordinate') ?? params.get('sll'))
  if (point) return { intent: 'place', ...point, ...(name && !coordinate(name) ? { name } : {}) }
  return target(params.get('address') ?? params.get('q'), 'place')
}

/** Reads a full Google or Apple Maps link; null for any other link, or one that names nothing. */
export function parseMapLink(link: string): MapLink | null {
  let url: URL
  try {
    url = new URL(link.trim())
  } catch {
    return null
  }
  if (url.protocol !== 'https:' && url.protocol !== 'http:') return null
  const host = url.hostname.toLowerCase()
  if (APPLE_HOSTS.has(host)) return apple(url)
  if (GOOGLE_HOSTS.has(host) && !SHORT_HOSTS.has(host)) {
    if (host !== 'maps.google.com' && !url.pathname.startsWith('/maps')) return null
    return google(url)
  }
  return null
}

/** The first map link in shared text, such as "Name\nhttps://maps.app.goo.gl/…". */
export function findMapLink(text: string): string | null {
  for (const match of text.matchAll(/https?:\/\/[^\s<>"]+/g)) {
    try {
      if (isMapLinkHost(new URL(match[0]).hostname)) return match[0]
    } catch {
      // Not a URL after all.
    }
  }
  return null
}
