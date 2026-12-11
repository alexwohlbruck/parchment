/** What a shared web path shows in a link preview, and the meta tags that carry it. */

export type PreviewTarget =
  | { kind: 'place'; osmId: string }
  | { kind: 'point'; lat: number; lng: number; name?: string }
  | { kind: 'directions'; from?: string; to?: string }
  | { kind: 'collection' | 'route' | 'canvas'; token: string }
  | { kind: 'app' }

export interface LinkCard {
  title: string
  description: string
  url: string
  image: string
}

const OSM_TYPES = new Set(['node', 'way', 'relation'])
const SHARED: Record<string, 'collection' | 'route' | 'canvas'> = { shared: 'collection', r: 'route', c: 'canvas' }

function decode(value: string): string {
  try {
    return decodeURIComponent(value.replace(/\+/g, ' '))
  } catch {
    return value
  }
}

function coordinate(text: string | undefined, limit: number): number | null {
  const value = text !== undefined && /^-?\d+(\.\d+)?$/.test(text) ? Number(text) : NaN
  return Number.isFinite(value) && Math.abs(value) <= limit ? value : null
}

/** A `wp` value's label: everything after the coordinate; none for `here` or a bare point. */
function waypointLabel(wp: string): string | undefined {
  const label = wp.split(',').slice(2).join(',').trim()
  return label || undefined
}

function point(lat: string | undefined, lng: string | undefined, name?: string): PreviewTarget {
  const la = coordinate(lat, 90)
  const ln = coordinate(lng, 180)
  if (la === null || ln === null) return { kind: 'app' }
  return { kind: 'point', lat: la, lng: ln, ...(name ? { name } : {}) }
}

/** Reads a web path (with its query) into what its preview describes. */
export function previewTarget(path: string): PreviewTarget {
  const [beforeQuery, query = ''] = path.split('#')[0].split('?')
  const segments = beforeQuery.split('/').filter(Boolean).map(decode)
  const [section, ...rest] = segments
  if (section === 'place') {
    if (rest[0] === 'location' && rest.length === 4) return point(rest[2], rest[3], rest[1].trim())
    if (rest[0] === 'coords' && rest.length === 3) return point(rest[1], rest[2])
    if (rest.length === 2 && OSM_TYPES.has(rest[0]) && /^\d+$/.test(rest[1])) {
      return { kind: 'place', osmId: `${rest[0]}/${rest[1]}` }
    }
    return { kind: 'app' }
  }
  if (section === 'directions' && rest.length === 0) {
    const stops = query
      .split('&')
      .filter((pair) => pair.startsWith('wp='))
      .map((pair) => decode(pair.slice(3)))
    if (stops.length === 0) return { kind: 'directions' }
    const from = stops.length > 1 ? waypointLabel(stops[0]) : undefined
    const to = waypointLabel(stops[stops.length - 1])
    return { kind: 'directions', ...(from ? { from } : {}), ...(to ? { to } : {}) }
  }
  if (section && SHARED[section] && rest.length === 1) return { kind: SHARED[section], token: rest[0] }
  return { kind: 'app' }
}

/** "1.2 mi" or "1.9 km"; short distances in feet or metres. */
export function formatDistance(meters: number, imperial: boolean): string {
  if (imperial) {
    const miles = meters / 1609.344
    return miles < 0.1 ? `${Math.round(meters * 3.28084)} ft` : `${miles.toFixed(1)} mi`
  }
  return meters < 1000 ? `${Math.round(meters)} m` : `${(meters / 1000).toFixed(1)} km`
}

/** "45 min" or "1 h 5 min". */
export function formatDuration(seconds: number): string {
  const minutes = Math.max(1, Math.round(seconds / 60))
  if (minutes < 60) return `${minutes} min`
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return rest ? `${hours} h ${rest} min` : `${hours} h`
}

/** A dropped pin's "lat, lng". */
export function formatCoordinates(lat: number, lng: number): string {
  return `${lat.toFixed(5)}, ${lng.toFixed(5)}`
}

function escape(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/** The `<head>` tags for a card: title, description, Open Graph and Twitter. */
export function cardMeta(card: LinkCard): string {
  const title = escape(card.title)
  const description = escape(card.description)
  const url = escape(card.url)
  const image = escape(card.image)
  return [
    `<title>${title}</title>`,
    `<meta name="description" content="${description}" />`,
    `<meta property="og:type" content="website" />`,
    `<meta property="og:site_name" content="Parchment" />`,
    `<meta property="og:title" content="${title}" />`,
    `<meta property="og:description" content="${description}" />`,
    `<meta property="og:url" content="${url}" />`,
    `<meta property="og:image" content="${image}" />`,
    `<meta name="twitter:card" content="summary" />`,
    `<meta name="twitter:title" content="${title}" />`,
    `<meta name="twitter:description" content="${description}" />`,
    `<meta name="twitter:image" content="${image}" />`,
  ].join('\n')
}
