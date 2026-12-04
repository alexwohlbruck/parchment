import { and, asc, count, eq } from 'drizzle-orm'
import { db } from '../../db'
import { mapStyles, type MapStyleRow } from '../../schema/map-styles.schema'
import { generateId } from '../../lib/id'
import { STYLE_TOOL_PARAMETERS, styleFromToolArguments } from '../../lib/map-style/palette'
import type { CustomMapStyle, MapStylePalette } from '../../types/map-style.types'
import type { LanguageModelCapability } from '../../types/language-model.types'

function serialize(row: MapStyleRow): CustomMapStyle {
  return {
    id: row.id,
    name: row.name,
    palette: row.palette,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
  }
}

export async function listMapStyles(userId: string): Promise<CustomMapStyle[]> {
  const rows = await db.select().from(mapStyles).where(eq(mapStyles.userId, userId)).orderBy(asc(mapStyles.createdAt))
  return rows.map(serialize)
}

export const MAX_MAP_STYLES = 100

export class MapStyleLimitError extends Error {}

export async function createMapStyle(
  userId: string,
  input: { name: string; palette: MapStylePalette },
): Promise<CustomMapStyle> {
  const [{ total }] = await db.select({ total: count() }).from(mapStyles).where(eq(mapStyles.userId, userId))
  if (total >= MAX_MAP_STYLES) throw new MapStyleLimitError()
  const [row] = await db
    .insert(mapStyles)
    .values({ id: generateId(), userId, name: input.name, palette: input.palette })
    .returning()
  return serialize(row)
}

export async function updateMapStyle(
  userId: string,
  id: string,
  input: { name?: string; palette?: MapStylePalette },
): Promise<CustomMapStyle | null> {
  const [row] = await db
    .update(mapStyles)
    .set({ ...input, updatedAt: new Date() })
    .where(and(eq(mapStyles.id, id), eq(mapStyles.userId, userId)))
    .returning()
  return row ? serialize(row) : null
}

export async function deleteMapStyle(userId: string, id: string): Promise<boolean> {
  const rows = await db
    .delete(mapStyles)
    .where(and(eq(mapStyles.id, id), eq(mapStyles.userId, userId)))
    .returning({ id: mapStyles.id })
  return rows.length > 0
}

const SYSTEM_PROMPT = `You design colour palettes for a vector street map, the way a cartographer would.
Given a description of a look, call set_map_style once with a short name, a font and every colour of both variants.

"light" is the map by day, "dark" the same style at night.
- Land colours are quiet so roads, labels and places stand out; parks, water and wood are told apart at a glance.
- Labels contrast strongly with the ground. A halo sits close to the colour it is drawn over.
- Road casings are a step darker than their fill by day and darker than the ground at night.
- Every colour is a six-digit hex such as #a1b2c3.`

const TOOL = {
  type: 'function' as const,
  function: { name: 'set_map_style', description: 'Set the map style', parameters: STYLE_TOOL_PARAMETERS },
}

export class MapStyleGenerationError extends Error {}

/** A palette for a described look, from whichever model the user's Ask access resolved to. */
export async function generateMapStyle(
  model: LanguageModelCapability,
  description: string,
): Promise<{ name: string; palette: MapStylePalette }> {
  const response = await model.complete({
    messages: [
      { role: 'system', content: SYSTEM_PROMPT },
      { role: 'user', content: description },
    ],
    tools: [TOOL],
    toolChoice: 'required',
    maxTokens: 6000,
  })
  const call = response.message.tool_calls?.find(c => c.function.name === TOOL.function.name)
  const style = call && styleFromToolArguments(call.function.arguments)
  if (!style) throw new MapStyleGenerationError('The model returned an incomplete palette')
  return { name: style.name ?? description.slice(0, 60), palette: style.palette }
}
