const BUSINESS_KEYS = [
  'amenity',
  'shop',
  'office',
  'craft',
  'leisure',
  'tourism',
  'healthcare',
  'club',
]

const KEPT_KEYS = new Set([
  'building',
  'level',
  'height',
  'min_height',
  'layer',
  'area',
  'indoor',
  'entrance',
  'note',
  'fixme',
])

const KEPT_PREFIXES = ['addr:', 'building:', 'roof:', 'level:']

function isKept(key: string) {
  return KEPT_KEYS.has(key) || KEPT_PREFIXES.some((p) => key.startsWith(p))
}

/** Whether the feature is something that can close, as opposed to a building or bench. */
export function isBusiness(tags: Record<string, string>) {
  return BUSINESS_KEYS.some((key) => tags[key])
}

/**
 * Retags a business that has closed, following OSM's lifecycle convention:
 * its type moves under `disused:` and everything that described the open
 * business goes, while the premises (building, address, level) stay.
 */
export function markClosed(
  tags: Record<string, string>,
  checkDate: string,
): Record<string, string> {
  const next: Record<string, string> = {}
  for (const [key, value] of Object.entries(tags)) {
    if (BUSINESS_KEYS.includes(key)) next[`disused:${key}`] = value
    else if (isKept(key) || key.startsWith('disused:')) next[key] = value
  }
  const oldNames = [tags.old_name, tags.name].filter(Boolean)
  if (oldNames.length) next.old_name = [...new Set(oldNames)].join(';')
  next.check_date = checkDate
  return next
}
