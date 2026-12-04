import { MapStylePaletteSchema } from '../../types/map-style-api.types'
import type { MapStylePalette } from '../../types/map-style.types'

type JsonSchema = {
  type?: string
  pattern?: string
  enum?: readonly unknown[]
  properties?: Record<string, JsonSchema>
}

function matches(schema: JsonSchema, value: unknown): boolean {
  if (schema.enum) return schema.enum.includes(value)
  if (schema.type === 'boolean') return typeof value === 'boolean'
  if (schema.type === 'string') {
    return typeof value === 'string' && (!schema.pattern || new RegExp(schema.pattern).test(value))
  }
  if (schema.type === 'object') {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return false
    return Object.entries(schema.properties ?? {}).every(([key, s]) => matches(s, (value as any)[key]))
  }
  return false
}

/** The palette a model handed back, keeping only the fields the schema names; null when any is missing or malformed. */
export function parsePalette(value: unknown): MapStylePalette | null {
  if (!matches(MapStylePaletteSchema as JsonSchema, value)) return null
  return pick(MapStylePaletteSchema as JsonSchema, value) as MapStylePalette
}

function pick(schema: JsonSchema, value: any): unknown {
  if (schema.type !== 'object') return value
  return Object.fromEntries(Object.entries(schema.properties ?? {}).map(([k, s]) => [k, pick(s, value[k])]))
}

const SEP = '_'
const colorsSchema = (MapStylePaletteSchema as JsonSchema).properties!.light

/** One flavor as a single level of `group_key` colours, which models fill in far more reliably than nested groups. */
function flatColors(): JsonSchema & { required: string[] } {
  const properties = Object.fromEntries(
    Object.entries(colorsSchema.properties!).flatMap(([group, s]) =>
      Object.entries(s.properties!).map(([key, color]) => [`${group}${SEP}${key}`, color]),
    ),
  )
  return { type: 'object', properties, required: Object.keys(properties) }
}

function nestColors(flat: Record<string, unknown>) {
  return Object.fromEntries(
    Object.entries(colorsSchema.properties!).map(([group, s]) => [
      group,
      Object.fromEntries(Object.keys(s.properties!).map(key => [key, flat[`${group}${SEP}${key}`]])),
    ]),
  )
}

const { font, uppercaseRoadLabels } = (MapStylePaletteSchema as JsonSchema).properties!

/** The parameters of the tool a model designs a style with. */
export const STYLE_TOOL_PARAMETERS = JSON.parse(
  JSON.stringify({
    type: 'object',
    properties: {
      name: { type: 'string', description: 'Two or three words' },
      font,
      uppercaseRoadLabels,
      light: { ...flatColors(), description: 'The map by day' },
      dark: { ...flatColors(), description: 'The same style at night' },
    },
    required: ['name', 'font', 'uppercaseRoadLabels', 'light', 'dark'],
  }),
)

/** Models sometimes send a nested object as a JSON string. */
const objectOf = (value: unknown): Record<string, unknown> | null => {
  if (typeof value === 'string') {
    try {
      return objectOf(JSON.parse(value))
    } catch {
      return null
    }
  }
  return value && typeof value === 'object' ? (value as Record<string, unknown>) : null
}

/** The style in a model's tool call, or null when any part is missing or malformed. */
export function styleFromToolArguments(raw: string): { name: string | null; palette: MapStylePalette } | null {
  const args = objectOf(raw)
  const light = objectOf(args?.light)
  const dark = objectOf(args?.dark)
  if (!args || !light || !dark) return null
  const palette = parsePalette({
    light: nestColors(light),
    dark: nestColors(dark),
    font: args.font,
    uppercaseRoadLabels: args.uppercaseRoadLabels,
  })
  if (!palette) return null
  const name = typeof args.name === 'string' && args.name.trim() ? args.name.trim().slice(0, 60) : null
  return { name, palette }
}
