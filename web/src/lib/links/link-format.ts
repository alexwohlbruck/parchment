/**
 * Parchment's link format, modelled on Google's Maps URLs. iOS and Android follow the same table, `test/fixtures/links/links.json`.
 */
export const APP_SCHEME = 'parchment'

/** The directions stop that stands for the person's location. */
export const HERE_WAYPOINT = 'here'

const TRAVEL_MODES: Record<string, string> = {
  driving: 'driving',
  walking: 'walking',
  bicycling: 'cycling',
  cycling: 'cycling',
  transit: 'transit',
}

const NUMBER = String.raw`-?\d+(?:\.\d+)?`
const POINT = new RegExp(String.raw`^\s*(${NUMBER})\s*,\s*(${NUMBER})\s*(?:,([\s\S]*))?$`)
const MAP_VIEW = new RegExp(String.raw`^/@(${NUMBER}),(${NUMBER})(?:[,/].*)?$`)

interface Point {
  lat: string
  lng: string
  label?: string
}

interface LinkParts {
  path: string
  query: string
  fragment: string
}

function point(text: string | undefined): Point | null {
  const match = text ? POINT.exec(text) : null
  if (!match) return null
  if (Math.abs(Number(match[1])) > 90 || Math.abs(Number(match[2])) > 180) return null
  const label = match[3]?.trim()
  return { lat: match[1], lng: match[2], ...(label ? { label } : {}) }
}

/** Percent-encodes all but A-Z a-z 0-9 - . _ ~ and the comma, the same on every client. */
export function encodeLinkValue(value: string): string {
  return encodeURIComponent(value)
    .replace(/[!'()*]/g, c => `%${c.charCodeAt(0).toString(16).toUpperCase()}`)
    .replace(/%2C/g, ',')
}

function decode(value: string): string {
  const spaced = value.replace(/\+/g, ' ')
  try {
    return decodeURIComponent(spaced)
  } catch {
    return spaced
  }
}

function params(query: string): Map<string, string> {
  const map = new Map<string, string>()
  for (const pair of query.split('&')) {
    if (!pair) continue
    const at = pair.indexOf('=')
    const name = decode(at < 0 ? pair : pair.slice(0, at))
    if (!map.has(name)) map.set(name, at < 0 ? '' : decode(pair.slice(at + 1)))
  }
  return map
}

/** The path, query and fragment of a web link, a `parchment://` link or a bare path. */
function parts(link: string): LinkParts {
  let rest = link.trim()
  const scheme = /^([a-z][a-z0-9+.-]*):/i.exec(rest)
  if (scheme) {
    rest = rest.slice(scheme[0].length)
    if (rest.startsWith('//')) {
      rest = rest.slice(2)
      const end = rest.search(/[/?#]/)
      const authority = end < 0 ? rest : rest.slice(0, end)
      rest = end < 0 ? '' : rest.slice(end)
      // `parchment://dir/…` names the section as its host.
      if (scheme[1].toLowerCase() === APP_SCHEME && authority) rest = `/${authority}${rest}`
    }
  }
  const hash = rest.indexOf('#')
  const fragment = hash < 0 ? '' : rest.slice(hash + 1)
  const beforeHash = hash < 0 ? rest : rest.slice(0, hash)
  const mark = beforeHash.indexOf('?')
  const path = mark < 0 ? beforeHash : beforeHash.slice(0, mark)
  return { path: path || '/', query: mark < 0 ? '' : beforeHash.slice(mark + 1), fragment }
}

function wp(p: Point): string {
  return `${p.lat},${p.lng}${p.label ? `,${encodeLinkValue(p.label)}` : ''}`
}

function search(text: string): string {
  return text.trim() ? `/search?q=${encodeLinkValue(text.trim())}` : '/search'
}

function directions(query: Map<string, string>): string {
  const destination = query.get('destination')?.trim()
  if (!destination) return '/directions'
  const to = point(destination)
  if (!to) return search(destination)
  const from = point(query.get('origin'))
  const via = (query.get('waypoints') ?? '').split('|').map(point).filter((p): p is Point => p !== null)
  const stops = [from ? wp(from) : HERE_WAYPOINT, ...via.map(wp), wp(to)]
  const mode = TRAVEL_MODES[(query.get('travelmode') ?? '').trim().toLowerCase()]
  return `/directions?${stops.map(s => `wp=${s}`).join('&')}${mode ? `&mode=${mode}` : ''}`
}

function placePath(p: Point, name?: string): string {
  return name
    ? `/place/location/${encodeLinkValue(name)}/${p.lat}/${p.lng}`
    : `/place/coords/${p.lat}/${p.lng}`
}

function place(query: Map<string, string>): string {
  const text = query.get('query')?.trim() ?? ''
  const at = point(query.get('ll'))
  const asPoint = point(text)
  if (at) return placePath(at, asPoint ? undefined : text || undefined)
  if (asPoint) return placePath(asPoint, asPoint.label)
  return text ? search(text) : '/'
}

/** The web path a documented-format link opens; null for any other path, which opens as it is. */
export function formatLinkPath(link: string): string | null {
  const { path, query } = parts(link)
  const view = MAP_VIEW.exec(path)
  if (view) {
    const at = point(`${view[1]},${view[2]}`)
    return at ? placePath(at) : null
  }
  const q = params(query)
  if (/^\/dir\/?$/i.test(path)) return directions(q)
  if (q.get('api') !== '1') return null
  if (/^\/search\/?$/i.test(path)) return search(q.get('query') ?? '')
  if (/^\/place\/?$/i.test(path)) return place(q)
  return null
}

/** The web path any Parchment link opens: the documented format rewritten, every other path as it is. */
export function linkPath(link: string): string {
  const formatted = formatLinkPath(link)
  if (formatted) return formatted
  const { path, query, fragment } = parts(link)
  return `${path}${query ? `?${query}` : ''}${fragment ? `#${fragment}` : ''}`
}
