/**
 * What a feature on a canvas says about itself, for the popup that opens when
 * it is clicked: a title, then its properties as readable rows.
 */

import type { CanvasLayer } from '@/types/canvas.types'

export type InspectedValue =
  | { kind: 'text'; text: string }
  | { kind: 'number'; text: string }
  | { kind: 'link'; text: string; href: string }

export interface InspectedRow {
  key: string
  label: string
  value: InspectedValue
}

export interface InspectedFeature {
  title: string | null
  rows: InspectedRow[]
}

/** The layer kinds whose features have something worth showing. */
export const INSPECTABLE_KINDS: CanvasLayer['kind'][] = [
  'data',
  'library',
  'style',
  'collection',
]

const TITLE_KEYS = ['name', 'title', 'label']

/**
 * Bookkeeping that every GIS tool and our own export leave on a feature:
 * ids, styling, and the record a mark exports with. None of it describes the
 * thing on the map.
 */
const HIDDEN_KEYS = new Set([
  'id',
  'fid',
  'ogc_fid',
  'objectid',
  'cartodb_id',
  'globalid',
  'shape_area',
  'shape_length',
  'shape_leng',
  'parchment',
  'styleurl',
  'stylehash',
  'stylemaphash',
  'marker-color',
  'marker-size',
  'marker-symbol',
  'stroke',
  'stroke-width',
  'stroke-opacity',
  'fill',
  'fill-opacity',
  'icon',
  'iconpack',
  'iconcolor',
  'visibility',
  'tessellate',
  'extrude',
])

/** Numbers under these keys are codes or dates, not quantities to group. */
const UNGROUPED_KEY = /year|code|zip|postal|fips|phone|ref|^id|_id$/i

const MAX_ROWS = 40

export function isHiddenProperty(key: string) {
  return (
    HIDDEN_KEYS.has(key.toLowerCase()) ||
    key.startsWith('_') ||
    key.startsWith('@')
  )
}

/** `opening_hours` and `populationDensity` both read as plain words. */
export function propertyLabel(key: string): string {
  const words = key
    .replace(/([a-z\d])([A-Z])/g, '$1 $2')
    .replace(/[_\-.:]+/g, ' ')
    .trim()
    .toLowerCase()
  return words ? words[0].toUpperCase() + words.slice(1) : key
}

function linkValue(text: string): InspectedValue | null {
  if (/^https?:\/\/\S+$/i.test(text)) {
    const shown = text.replace(/^https?:\/\/(www\.)?/i, '').replace(/\/$/, '')
    return { kind: 'link', text: shown, href: text }
  }
  if (/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(text)) {
    return { kind: 'link', text, href: `mailto:${text}` }
  }
  return null
}

/** Object and array properties arrive as JSON text from the engine's query. */
function parsedJson(text: string): unknown {
  if (!/^[[{]/.test(text)) return undefined
  try {
    return JSON.parse(text)
  } catch {
    return undefined
  }
}

export function formatPropertyValue(
  key: string,
  value: unknown,
  locale?: string,
  words = { yes: 'Yes', no: 'No' },
): InspectedValue | null {
  if (value === null || value === undefined) return null

  if (typeof value === 'boolean') {
    return { kind: 'text', text: value ? words.yes : words.no }
  }

  if (typeof value === 'number') {
    if (!Number.isFinite(value)) return null
    // A bare four-digit whole number is nearly always a year.
    const looksLikeYear = Number.isInteger(value) && value >= 1000 && value <= 2100
    const grouped = !UNGROUPED_KEY.test(key) && !looksLikeYear
    return {
      kind: 'number',
      text: new Intl.NumberFormat(locale, {
        maximumFractionDigits: Math.abs(value) < 1 ? 4 : 2,
        useGrouping: grouped,
      }).format(value),
    }
  }

  if (Array.isArray(value)) {
    const parts = value
      .map(item => formatPropertyValue(key, item, locale, words)?.text)
      .filter((part): part is string => !!part)
    return parts.length ? { kind: 'text', text: parts.join(', ') } : null
  }

  if (typeof value === 'object') return null

  const text = String(value).trim()
  if (!text) return null
  const json = parsedJson(text)
  if (json !== undefined) {
    return Array.isArray(json) ? formatPropertyValue(key, json, locale, words) : null
  }
  return linkValue(text) ?? { kind: 'text', text }
}

/**
 * A feature's properties as a title and rows, with bookkeeping hidden and
 * values formatted to read: numbers grouped, links clickable, true as Yes.
 */
export function inspectFeature(
  properties: Record<string, unknown> | null | undefined,
  options: { locale?: string; yes?: string; no?: string } = {},
): InspectedFeature {
  const words = { yes: options.yes ?? 'Yes', no: options.no ?? 'No' }
  const entries = Object.entries(properties ?? {})

  const titleEntry = TITLE_KEYS.map(wanted =>
    entries.find(([key, value]) => key.toLowerCase() === wanted && value !== '' && value != null),
  ).find(Boolean)
  const title = titleEntry ? String(titleEntry[1]) : null

  const rows: InspectedRow[] = []
  for (const [key, raw] of entries) {
    if (titleEntry && key === titleEntry[0]) continue
    if (isHiddenProperty(key)) continue
    const value = formatPropertyValue(key, raw, options.locale, words)
    if (!value) continue
    rows.push({ key, label: propertyLabel(key), value })
    if (rows.length >= MAX_ROWS) break
  }
  return { title, rows }
}

/**
 * Which canvas layer drew a map layer, from its id.
 *
 * Map layer ids are the canvas layer's id with a render suffix (see
 * `scopedId`), so the longest canvas layer id that the remainder starts with
 * is the owner — `cl-ab` must not claim `cl-abc-points`.
 */
export function canvasLayerForMapLayer<T extends { id: string }>(
  mapLayerId: string,
  prefix: string,
  layers: T[],
): T | null {
  if (!mapLayerId.startsWith(prefix)) return null
  const rest = mapLayerId.slice(prefix.length)
  let owner: T | null = null
  for (const layer of layers) {
    const owns = rest === layer.id || rest.startsWith(`${layer.id}-`)
    if (owns && (!owner || layer.id.length > owner.id.length)) owner = layer
  }
  return owner
}
