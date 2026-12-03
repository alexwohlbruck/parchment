export interface Bbox {
  west: number
  south: number
  east: number
  north: number
}

/** Parse a bbox string "west,south,east,north" into numbers, or null. */
export function parseBbox(s: string): Bbox | null {
  const parts = s.split(',').map(Number)
  if (parts.length !== 4 || parts.some((n) => Number.isNaN(n))) return null
  const [west, south, east, north] = parts
  return { west, south, east, north }
}
