const ESCAPES: Record<string, string> = { '\\': '\\\\', '"': '\\"', '\n': '\\n', '\t': '\\t' }

/** A value quoted as an Overpass QL string literal. */
export function overpassString(value: string): string {
  const escaped = value
    .replace(/[\u0000-\u0008\u000b-\u001f\u007f]/g, '')
    .replace(/[\\"\n\t]/g, (char) => ESCAPES[char]!)
  return `"${escaped}"`
}

/** An exact-match tag filter, e.g. `["amenity"="cafe"]`, one bracket per tag. */
export function overpassTagFilter(tags: Record<string, string>): string {
  return Object.entries(tags)
    .map(([key, value]) => `[${overpassString(key)}=${overpassString(value)}]`)
    .join('')
}
