import { computeAirQuality, type AqiComponents } from './aqi'
import type { AirQuality } from '../../types/integration.types'

// Molecular weights for ppb→µg/m³ (µg/m³ = ppb × MW / 24.45 at 25 °C, 1 atm).
const MW: Record<string, number> = {
  o3: 48.0,
  no2: 46.0055,
  so2: 64.066,
  co: 28.01,
}

// OpenAQ parameter name → our component key.
const PARAM_MAP: Record<string, keyof AqiComponents> = {
  pm25: 'pm2_5',
  'pm2.5': 'pm2_5',
  pm10: 'pm10',
  o3: 'o3',
  no2: 'no2',
  so2: 'so2',
  co: 'co',
}

export interface OpenAqSensor {
  id: number
  parameter?: { name?: string; units?: string }
}

export interface OpenAqLocation {
  id: number
  name?: string
  country?: { code?: string } | string | null
  coordinates?: { latitude?: number; longitude?: number }
  sensors?: OpenAqSensor[]
}

export interface OpenAqLatest {
  sensorsId?: number
  value?: number
  datetime?: { utc?: string } | string
}

export interface AirQualityStation {
  id: number
  name: string
  lat: number
  lng: number
  components: AqiComponents
  airQuality: AirQuality | null
  updatedAt?: string
}

// ---------------------------------------------------------------------------
// Pure transforms (unit-tested; no network)
// ---------------------------------------------------------------------------

/** Normalize an OpenAQ measurement to µg/m³ (gases may arrive in ppm/ppb). */
export function toMicrogramsPerM3(
  key: keyof AqiComponents,
  value: number,
  units?: string,
): number {
  const u = (units || '').toLowerCase().replace(/\s/g, '')
  const mw = MW[key]
  // Particulates and already-µg/m³ values pass through unchanged.
  if (!mw || u === '' || u === 'µg/m³' || u === 'ug/m3' || u === 'µg/m3')
    return value
  if (u === 'ppm') return (value * 1000 * mw) / 24.45
  if (u === 'ppb') return (value * mw) / 24.45
  return value
}

export function countryCode(loc: OpenAqLocation): string | undefined {
  if (!loc.country) return undefined
  return typeof loc.country === 'string' ? loc.country : loc.country.code
}

/** Assemble one station's components + regional AQI from OpenAQ data. */
export function assembleStation(
  loc: OpenAqLocation,
  latest: OpenAqLatest[],
): AirQualityStation | null {
  const lat = loc.coordinates?.latitude
  const lng = loc.coordinates?.longitude
  if (lat == null || lng == null) return null

  const byId = new Map<number, OpenAqLatest>()
  for (const l of latest) if (l.sensorsId != null) byId.set(l.sensorsId, l)

  const components: AqiComponents = {}
  let updatedAt: string | undefined
  for (const sensor of loc.sensors ?? []) {
    const key = PARAM_MAP[(sensor.parameter?.name || '').toLowerCase()]
    if (!key) continue
    const m = byId.get(sensor.id)
    if (!m || m.value == null) continue
    components[key] = toMicrogramsPerM3(key, m.value, sensor.parameter?.units)
    const dt = typeof m.datetime === 'string' ? m.datetime : m.datetime?.utc
    if (dt && (!updatedAt || dt > updatedAt)) updatedAt = dt
  }

  if (Object.keys(components).length === 0) return null

  return {
    id: loc.id,
    name: loc.name || 'Station',
    lat,
    lng,
    components,
    airQuality: computeAirQuality(components, countryCode(loc)),
    updatedAt,
  }
}

// ---------------------------------------------------------------------------
// Network (defensive; degrades to null/[] without a key)
// ---------------------------------------------------------------------------
