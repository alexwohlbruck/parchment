import dayjs from 'dayjs'

/** OSM tag keys whose values represent dates */
export const DATE_KEYS = new Set([
  'start_date', 'end_date', 'opening_date', 'construction:date',
  'demolished:date', 'check_date', 'survey:date',
])

/** OSM tag keys whose bare numeric values are metres */
export const LENGTH_KEYS = new Set([
  'height', 'min_height', 'ele', 'width', 'length', 'depth', 'diameter',
  'maxheight', 'maxwidth', 'maxlength',
])

export const METRES_RE = /^(-?\d+(?:\.\d+)?)\s*m?$/

/**
 * Parse an OSM date value which may be:
 *   YYYY           → year only
 *   YYYY-MM        → month + year
 *   YYYY-MM-DD     → full date
 * Returns a formatted human-friendly string, or null if unparseable.
 */
export function formatOsmDate(value: string): string | null {
  const yearOnly = /^\d{4}$/.exec(value)
  if (yearOnly) return value // e.g. "1985"

  const yearMonth = /^(\d{4})-(\d{2})$/.exec(value)
  if (yearMonth) {
    const d = dayjs(`${value}-01`)
    return d.isValid() ? d.format('MMMM YYYY') : null // "June 1985"
  }

  const fullDate = /^\d{4}-\d{2}-\d{2}$/.exec(value)
  if (fullDate) {
    const d = dayjs(value)
    return d.isValid() ? d.format('MMMM D, YYYY') : null // "June 15, 1985"
  }

  return null
}

const KEY_PRIORITY: string[] = [
  'capacity', 'seats', 'rooms', 'beds',
  'access', 'fee', 'charge', 'toll', 'maxstay',
  'wheelchair',
  'indoor', 'covered', 'lit', 'surface', 'level', 'building:levels',
  'bicycle_parking', 'parking', 'cargo_bike',
  'drinking_water', 'bottle', 'seasonal',
  'internet_access',
  'toilets', 'shower', 'changing_table',
  'smoking',
  'operator', 'brand', 'network', 'ref',
  'delivery', 'takeaway', 'outdoor_seating', 'drive_through',
  'cuisine',
]

export interface TagGroup {
  rootKey: string
  rootValue?: string
  subtags: Array<{ subKey: string; fullKey: string; value: string }>
}

export function groupOsmTags(tags: Record<string, string>): TagGroup[] {
  const groups = new Map<string, TagGroup>()

  for (const [key, value] of Object.entries(tags)) {
    const colonIdx = key.indexOf(':')
    if (colonIdx === -1) {
      // Root-level key (no colon)
      const g = groups.get(key) || { rootKey: key, subtags: [] }
      g.rootValue = value
      groups.set(key, g)
    } else {
      // Sub-key: group under the root prefix
      const rootKey = key.substring(0, colonIdx)
      const subKey = key.substring(colonIdx + 1)
      const g = groups.get(rootKey) || { rootKey, subtags: [] }
      g.subtags.push({ subKey, fullKey: key, value })
      groups.set(rootKey, g)
    }
  }

  // Sort by priority list, then alphabetically
  return [...groups.values()].sort((a, b) => {
    const ai = KEY_PRIORITY.indexOf(a.rootKey)
    const bi = KEY_PRIORITY.indexOf(b.rootKey)
    if (ai !== -1 && bi !== -1) return ai - bi
    if (ai !== -1) return -1
    if (bi !== -1) return 1
    return a.rootKey.localeCompare(b.rootKey)
  })
}
