import type { MapStyleId } from '@/types/map.types'
import { getCustomColorTint } from '@/lib/color/color-tint'
import { themeTokens } from '@/lib/map-style/themes'

export type FlavorId = 'light' | 'dark'

/** Place categories, matching `server/src/lib/category/category-palette.ts`. */
export type PlaceCategoryId =
  | 'food_and_drink' | 'education' | 'medical' | 'sport_and_leisure'
  | 'store' | 'arts_and_entertainment' | 'commercial_services' | 'park'
  | 'default'

/**
 * Fallback POI tints, used until the category palette loads. Mirrors the
 * fallback in `category-palette.store.ts`; callers should pass the live
 * palette so the basemap tracks whatever the server serves.
 */
export const FALLBACK_CATEGORY_COLORS: Record<FlavorId, Record<PlaceCategoryId, string>> = {
  light: {
    food_and_drink: '#FF9933',
    education: 'hsl(30, 50%, 38%)',
    medical: 'hsl(0, 90%, 60%)',
    sport_and_leisure: 'hsl(190, 75%, 38%)',
    store: 'hsl(210, 75%, 53%)',
    arts_and_entertainment: 'hsl(320, 85%, 60%)',
    commercial_services: 'hsl(250, 75%, 60%)',
    park: 'hsl(110, 70%, 28%)',
    default: 'hsl(210, 20%, 43%)',
  },
  dark: {
    food_and_drink: '#FBCB6A',
    education: 'hsl(30, 50%, 70%)',
    medical: 'hsl(0, 70%, 70%)',
    sport_and_leisure: 'hsl(190, 60%, 70%)',
    store: 'hsl(210, 70%, 75%)',
    arts_and_entertainment: 'hsl(320, 70%, 75%)',
    commercial_services: 'hsl(260, 70%, 75%)',
    park: 'hsl(110, 55%, 65%)',
    default: 'hsl(210, 20%, 70%)',
  },
}

const CATEGORY_PREFIX = '@@category:'

/** A palette colour run through the icon-tile treatment; see `tintOf`. */
const CATEGORY_TINT_PREFIX = /^@@category-(plate|ink|ring|dot-fill|dot-edge):/

/** A literal colour run through the same treatment. */
const TINT_PREFIX = /^@@tint-(plate|ink|ring):/

export function tokenMap(flavor: FlavorId, mapStyle?: MapStyleId): Record<string, string> {
  return themeTokens(mapStyle, flavor)
}

/**
 * The plate, the glyph and the ring a colour tints to — the same three the
 * place header's icon tile wears, from the same function, so the two cannot
 * drift. `poi-badge.ts` composites the badge from them.
 *
 * Falls back to the colour itself if it will not parse, which draws a flat
 * badge rather than none at all.
 */
function tintOf(color: string, kind: string, flavor: FlavorId): string {
  const dot = kind.startsWith('dot-')
  const tint = getCustomColorTint(color, dot ? 'dot' : 'solid', flavor === 'dark')
  if (!tint) return color
  if (kind === 'dot-fill') return tint.foreground
  if (kind === 'dot-edge') return tint.background ?? color
  if (kind === 'ink') return tint.foreground
  if (kind === 'ring') return tint.ring ?? tint.foreground
  return tint.background ?? color
}

/**
 * Replace every `"@token"` in a value with the flavor's colour.
 *
 * Category tokens resolve one step further, to the live palette, so a POI on
 * the basemap is the same colour as the same place in search results.
 */
export function resolve(
  value: unknown,
  tokens: Record<string, string>,
  categories: Record<string, string>,
  flavor: FlavorId,
): any {
  if (typeof value === 'string') {
    if (!value.startsWith('@')) return value
    const resolved = value.startsWith('@@') ? value : tokens[value.slice(1)]
    if (resolved === undefined) return value
    if (resolved.startsWith(CATEGORY_PREFIX)) {
      const category = resolved.slice(CATEGORY_PREFIX.length)
      return categories[category] ?? categories.default
    }
    const tinted = CATEGORY_TINT_PREFIX.exec(resolved)
    if (tinted) {
      const category = resolved.slice(tinted[0].length)
      return tintOf(categories[category] ?? categories.default, tinted[1], flavor)
    }
    const literal = TINT_PREFIX.exec(resolved)
    if (literal) return tintOf(resolved.slice(literal[0].length), literal[1], flavor)
    return resolved
  }
  if (Array.isArray(value)) return value.map(v => resolve(v, tokens, categories, flavor))
  if (value && typeof value === 'object') {
    const out: Record<string, unknown> = {}
    for (const [k, v] of Object.entries(value)) out[k] = resolve(v, tokens, categories, flavor)
    return out
  }
  return value
}

export interface PoiBadgeColors {
  plate: string
  ink: string
  ring: string
  lift: string
}

/** The badge colours the basemap would give a POI tinted `color`. */
export function poiBadgeTint(color: string, flavor: FlavorId): PoiBadgeColors {
  return {
    plate: tintOf(color, 'plate', flavor),
    ink: tintOf(color, 'ink', flavor),
    ring: tintOf(color, 'ring', flavor),
    lift: tokenMap(flavor).poi_lift,
  }
}

/** The badge colours a basemap POI of `category` wears; its lettering takes the ink. */
export function poiBadgeColors(
  category: string,
  flavor: FlavorId,
  categoryColors?: Partial<Record<PlaceCategoryId, string>>,
): PoiBadgeColors {
  const tokens = tokenMap(flavor)
  const categories = { ...FALLBACK_CATEGORY_COLORS[flavor], ...categoryColors }
  const id = tokens[`poi_plate_${category}`] ? category : 'default'
  const color = (token: string) => resolve(`@${token}`, tokens, categories, flavor) as string
  return {
    plate: color(`poi_plate_${id}`),
    ink: color(`poi_ink_${id}`),
    ring: color(`poi_ring_${id}`),
    lift: color('poi_lift'),
  }
}
