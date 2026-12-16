/** A street line with the unit and floor an office address adds after the house: "112 S Tryon St STE 650". */
export interface StreetParts {
  street: string
  unit?: string
  /** The floor as the address numbers it. */
  floor?: string
}

const UNIT = String.raw`(?:suite|ste|unit|apt|room|rm|office|#)\.?\s*#?\s*([A-Za-z]?\d[\w-]*|[A-Za-z])`
const FLOOR = String.raw`(?:floor|fl|flr|level)\.?\s*(\d{1,3})|(\d{1,3})(?:st|nd|rd|th)\s+(?:floor|fl|flr)\.?`
const TRAILING = new RegExp(String.raw`[\s,]+(?:${UNIT}|${FLOOR})$`, 'i')
const WHOLE = new RegExp(String.raw`^(?:${UNIT}|${FLOOR})$`, 'i')

export function streetParts(line: string): StreetParts {
  const [first = '', ...rest] = line.split(',').map((part) => part.trim()).filter(Boolean)
  const parts: StreetParts = { street: first }
  const note = (match: RegExpMatchArray) => {
    if (match[1]) parts.unit ??= match[1]
    else parts.floor ??= match[2] ?? match[3]
  }
  for (let match = parts.street.match(TRAILING); match; match = parts.street.match(TRAILING)) {
    const street = parts.street.slice(0, match.index).trim()
    if (!street) break
    note(match)
    parts.street = street
  }
  for (const part of rest) {
    const match = part.match(WHOLE)
    if (match) note(match)
  }
  return parts
}

/** North American offices number suites by floor: 650 is on the 6th, 1210 on the 12th. */
export function suiteFloor(unit: string | undefined): number | undefined {
  const floor = Number(unit?.match(/^(\d{1,2})\d{2}$/)?.[1])
  return floor > 0 ? floor : undefined
}

/** Countries that call the ground floor the 1st. */
const GROUND_IS_FIRST = new Set(['US', 'CA', 'RU', 'UA', 'BY', 'CN', 'JP', 'KR', 'TW'])

/** The OSM `level` of a floor as a country numbers it, ground being 0; unknown when the country is. */
export function floorLevel(floor: number, country: string | undefined): string | undefined {
  if (!country || !Number.isInteger(floor) || floor < 1) return undefined
  return String(GROUND_IS_FIRST.has(country.toUpperCase()) ? floor - 1 : floor)
}

/** The tags of the smallest building around a point. */
export function buildingAround(containers: { tags?: Record<string, string> }[]): Record<string, string> | undefined {
  return containers.find(({ tags }) => tags?.building && tags.building !== 'no')?.tags
}

/** Office storeys run about 4 m, so a height bounds the floors without overcounting them. */
const STOREY_M = 4

/** A building's storeys as mapped: its `building:levels`, else what its height allows. */
export function mappedStoreys(tags: Record<string, string>): number | undefined {
  const levels = Number(tags['building:levels'])
  if (levels > 0) return levels
  const height = Number.parseFloat(tags.height ?? '')
  return height > 0 ? Math.floor(height / STOREY_M) || undefined : undefined
}
