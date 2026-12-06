/**
 * What each property of a dataset looks like: numeric or not, how many
 * distinct values, which ones are common. Drives both the style pickers and
 * the default style a new layer gets.
 */
import type { Feature } from 'geojson'

export interface PropertyProfile {
  name: string
  numeric: boolean
  /** Features with a non-empty value. */
  filled: number
  distinct: number
  /** Distinct values by frequency, most common first. */
  values: { value: string; count: number }[]
  min: number
  max: number
}

/** Plenty to judge a column by; profiling every row of a big file is waste. */
const PROFILE_SAMPLE = 5000

/** A number, or a string that reads as one; CSV columns arrive as strings. */
export function toNumber(value: unknown): number | null {
  if (typeof value === 'number') return Number.isFinite(value) ? value : null
  if (typeof value !== 'string' || !value.trim()) return null
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : null
}

function isEmpty(value: unknown) {
  return value === null || value === undefined || value === ''
}

export function profileProperties(features: Feature[]): PropertyProfile[] {
  const step = Math.max(1, Math.floor(features.length / PROFILE_SAMPLE))
  const columns = new Map<string, unknown[]>()
  for (let i = 0; i < features.length; i += step) {
    for (const [key, value] of Object.entries(features[i].properties ?? {})) {
      if (typeof value === 'object' && value !== null) continue
      let column = columns.get(key)
      if (!column) columns.set(key, (column = []))
      if (!isEmpty(value)) column.push(value)
    }
  }

  return [...columns].map(([name, column]) => {
    const counts = new Map<string, number>()
    let numbers = 0
    let min = Infinity
    let max = -Infinity
    for (const value of column) {
      const key = String(value)
      counts.set(key, (counts.get(key) ?? 0) + 1)
      const number = toNumber(value)
      if (number === null) continue
      numbers++
      if (number < min) min = number
      if (number > max) max = number
    }
    const values = [...counts]
      .map(([value, count]) => ({ value, count }))
      .sort((a, b) => b.count - a.count)
    return {
      name,
      numeric: column.length > 0 && numbers / column.length >= 0.9,
      filled: column.length,
      distinct: counts.size,
      values,
      min,
      max,
    }
  })
}

export function numericValues(features: Feature[], property: string): number[] {
  const values: number[] = []
  for (const feature of features) {
    const value = toNumber(feature.properties?.[property])
    if (value !== null) values.push(value)
  }
  return values
}

const IDENTIFIER = /(^|_|\b)(id|fid|gid|objectid|uuid|code|fips|iso|geoid|zip)$|^(id|fid)_/i
const COORDINATE = /^(lat|lon|lng|latitude|longitude|x|y|easting|northing)$/i
const MEASURE =
  /pop|density|rate|percent|pct|share|income|gdp|value|count|total|amount|price|score|area|age|median|mean|sum/i

/** A property worth colouring by value: a measure, not a key or a position. */
export function isGraduatable(profile: PropertyProfile, featureCount: number) {
  if (!profile.numeric || profile.max <= profile.min) return false
  if (IDENTIFIER.test(profile.name) || COORDINATE.test(profile.name)) return false
  if (profile.filled < featureCount * 0.5) return false
  return profile.distinct >= Math.min(5, featureCount)
}

/** A property worth colouring by category: few values, each shared. */
export function isCategorical(profile: PropertyProfile, featureCount: number) {
  if (profile.numeric && profile.distinct > 12) return false
  if (IDENTIFIER.test(profile.name) || COORDINATE.test(profile.name)) return false
  if (profile.filled < featureCount * 0.5) return false
  return (
    profile.distinct >= 2 &&
    profile.distinct <= 12 &&
    profile.distinct < profile.filled
  )
}

/** Measures with a telling name first, then in file order. */
export function rankMeasures(profiles: PropertyProfile[]): PropertyProfile[] {
  return [...profiles].sort(
    (a, b) => Number(MEASURE.test(b.name)) - Number(MEASURE.test(a.name)),
  )
}
