import makiIconNames from '@mapbox/maki/layouts/all.json'
import type { PlaceCategory, PlaceIcon } from '../../types/place.types'
import type { MatchResult } from '../osm/osm-presets'
import { getPresetById } from '../osm/osm-presets'
import { logWarn } from '../logger'
import { getPlaceCategory } from '../category/category-palette'

/**
 * Maps common maki icon names to lucide equivalents.
 * Only includes icons where a good lucide match exists.
 */
const makiToLucideMap: Record<string, string> = {
  // Food & Drink
  'maki-restaurant': 'UtensilsCrossed',
  'maki-cafe': 'Coffee',
  'maki-bar': 'Wine',
  'maki-beer': 'Beer',
  'maki-fast-food': 'Sandwich',
  'maki-ice-cream': 'IceCreamCone',
  'maki-bakery': 'CakeSlice',

  // Education
  'maki-school': 'GraduationCap',
  'maki-college': 'GraduationCap',
  'maki-library': 'BookOpen',

  // Medical
  'maki-hospital': 'Hospital',
  'maki-pharmacy': 'Pill',
  'maki-doctor': 'Stethoscope',
  'maki-dentist': 'Smile',
  'maki-veterinary': 'PawPrint',

  // Sport & Leisure
  'maki-swimming': 'Waves',
  'maki-soccer': 'CircleDot',
  'maki-tennis': 'CircleDot',
  'maki-golf': 'Flag',
  'maki-fitness-centre': 'Dumbbell',
  'maki-playground': 'Baby',
  'maki-stadium': 'Trophy',
  'maki-pitch': 'Trophy',

  // Stores
  'maki-grocery': 'ShoppingCart',
  'maki-shop': 'ShoppingBag',
  'maki-clothing-store': 'Shirt',
  'maki-convenience': 'Store',
  'maki-marketplace': 'Store',

  // Arts & Entertainment
  'maki-museum': 'Landmark',
  'maki-theatre': 'Drama',
  'maki-cinema': 'Clapperboard',
  'maki-art-gallery': 'Palette',
  'maki-music': 'Music',
  'maki-attraction': 'Star',
  'maki-viewpoint': 'Eye',
  'maki-castle': 'Castle',
  'maki-monument': 'Landmark',

  // Commercial Services
  'maki-bank': 'Landmark',
  'maki-post': 'Mail',
  'maki-fuel': 'Fuel',
  'maki-parking': 'ParkingSquare',
  'maki-car': 'Car',
  'maki-car-rental': 'Car',
  'maki-lodging': 'Hotel',
  'maki-campsite': 'Tent',

  // Parks & Nature
  'maki-park': 'Trees',
  'maki-garden': 'Flower2',
  'maki-wetland': 'Droplets',
  'maki-mountain': 'Mountain',

  // Transport
  'maki-bus': 'Bus',
  'maki-rail': 'TrainFront',
  'maki-rail-light': 'TramFront',
  'maki-rail-metro': 'TrainFront',
  'maki-airport': 'Plane',
  'maki-ferry': 'Ship',
  'maki-bicycle': 'Bike',
  'maki-bicycle-share': 'Bike',
  'maki-taxi': 'Car',

  // Other
  'maki-place-of-worship': 'Church',
  'maki-religious-christian': 'Church',
  'maki-religious-muslim': 'Moon',
  'maki-religious-jewish': 'Star',
  'maki-cemetery': 'Cross',
  'maki-fire-station': 'Flame',
  'maki-police': 'Shield',
  'maki-town-hall': 'Building2',
  'maki-embassy': 'Building',
  'maki-information': 'Info',
  'maki-toilet': 'Bath',
  'maki-drinking-water': 'GlassWater',
  'maki-telephone': 'Phone',
  'maki-recycling': 'Recycle',
  'maki-waste-basket': 'Trash2',
}

/**
 * Maps temaki and other non-maki icon pack names to lucide or maki equivalents.
 */
const nonMakiFallbackMap: Record<string, { icon: string; iconPack: 'lucide' | 'maki' }> = {
  // temaki icons → maki equivalents (prefer maki when available)
  'temaki-tram': { icon: 'rail-light', iconPack: 'maki' },
  'temaki-bus': { icon: 'bus', iconPack: 'maki' },
  'temaki-train': { icon: 'rail', iconPack: 'maki' },
  'temaki-subway': { icon: 'rail-metro', iconPack: 'maki' },
  'temaki-ferry': { icon: 'ferry', iconPack: 'maki' },
  'temaki-board_train': { icon: 'rail', iconPack: 'maki' },
  'temaki-board_bus': { icon: 'bus', iconPack: 'maki' },
  'temaki-board_tram': { icon: 'rail-light', iconPack: 'maki' },
  'temaki-airport': { icon: 'airport', iconPack: 'maki' },
  'temaki-tree_and_bench': { icon: 'park', iconPack: 'maki' },
  'temaki-bench': { icon: 'picnic-site', iconPack: 'maki' },
  'temaki-tree': { icon: 'park', iconPack: 'maki' },
  'temaki-playground': { icon: 'playground', iconPack: 'maki' },
  'temaki-car_wash': { icon: 'car-repair', iconPack: 'maki' },
  'temaki-car_parked': { icon: 'parking', iconPack: 'maki' },
  'temaki-car_structure': { icon: 'parking-garage', iconPack: 'maki' },
  'temaki-gas': { icon: 'fuel', iconPack: 'maki' },
  'temaki-construction': { icon: 'construction', iconPack: 'maki' },
  'temaki-museum': { icon: 'museum', iconPack: 'maki' },
  'temaki-school': { icon: 'school', iconPack: 'maki' },
  'temaki-pedestrian': { icon: 'marker', iconPack: 'maki' },
  'temaki-storage_tank': { icon: 'industry', iconPack: 'maki' },
  'temaki-power': { icon: 'industry', iconPack: 'maki' },
  // Device charging stations: a plug reads better than the generic marker.
  'temaki-electronic': { icon: 'PlugZap', iconPack: 'lucide' },
  'temaki-shinto': { icon: 'religious-shinto', iconPack: 'maki' },
  'temaki-rail_profile': { icon: 'rail', iconPack: 'maki' },
  'temaki-light_rail': { icon: 'rail-light', iconPack: 'maki' },
  'temaki-stop_position': { icon: 'rail-light', iconPack: 'maki' },
  'temaki-bicycle_rental': { icon: 'bicycle-share', iconPack: 'maki' },
  'temaki-bicycle_parked': { icon: 'bicycle', iconPack: 'maki' },
  'temaki-bicycle_repair': { icon: 'bicycle', iconPack: 'maki' },
  'temaki-vending_machine': { icon: 'convenience', iconPack: 'maki' },
  'temaki-art_gallery': { icon: 'art-gallery', iconPack: 'maki' },
  'temaki-ice_cream': { icon: 'ice-cream', iconPack: 'maki' },
  'temaki-laundry': { icon: 'laundry', iconPack: 'maki' },
  'temaki-briefcase': { icon: 'commercial', iconPack: 'maki' },

  // fas (Font Awesome) icons → maki equivalents
  'fas-concierge-bell': { icon: 'lodging', iconPack: 'maki' },
  'fas-swimming-pool': { icon: 'swimming', iconPack: 'maki' },
  'fas-clinic-medical': { icon: 'hospital', iconPack: 'maki' },
  'fas-briefcase-medical': { icon: 'hospital', iconPack: 'maki' },
  'fas-drumstick-bite': { icon: 'fast-food', iconPack: 'maki' },
  'fas-charging-station': { icon: 'charging-station', iconPack: 'maki' },
  'fas-synagogue': { icon: 'religious-jewish', iconPack: 'maki' },
  'fas-mosque': { icon: 'religious-muslim', iconPack: 'maki' },
  'fas-church': { icon: 'religious-christian', iconPack: 'maki' },
  'fas-cross': { icon: 'cemetery', iconPack: 'maki' },
  'fas-dumpster': { icon: 'waste-basket', iconPack: 'maki' },
  'fas-paw': { icon: 'veterinary', iconPack: 'maki' },

  // iD icons → lucide fallbacks (no maki equivalent)
  'iD-line': { icon: 'Minus', iconPack: 'lucide' },
  'iD-area': { icon: 'Square', iconPack: 'lucide' },
  'iD-relation': { icon: 'GitBranch', iconPack: 'lucide' },
}

export type ResolvedIcon = { icon: string; iconPack: 'lucide' | 'maki' }

const ICON_PACK_PREFIX = /^(maki|iD|temaki|fas|roentgen)-/

/**
 * Every glyph the client can actually draw from the Maki sheet.
 *
 * The list ships with the package, so this is the icon set itself rather than a
 * copy of it that can fall behind. It exists because the client's fallback for
 * a name Maki does not have is a map pin, silently — and two thirds of the iD
 * schema used to land there: an icon like `fas-pepper-hot` had its prefix
 * stripped and was handed on as the Maki name `pepper-hot`, which does not
 * exist, so every Mexican restaurant in the app drew a pin.
 */
const MAKI_ICONS = new Set<string>(makiIconNames as string[])

/**
 * A name as Maki spells it, or null if Maki has no such glyph.
 *
 * Maki hyphenates (`fast-food`) where OSM and the iD schema underscore
 * (`fast_food`), so the two only ever differed by that. It is the same
 * substitution the basemap's sprite builder makes to let `icon-image` resolve
 * an OpenMapTiles class straight out of the sheet — see the alias pass in
 * `web/scripts/build-sprite.mjs` — which is what makes a place's icon in the
 * app and the badge under it on the map the same glyph.
 */
function makiName(name: string): string | null {
  const hyphenated = name.replace(/_/g, '-')
  return MAKI_ICONS.has(hyphenated) ? hyphenated : null
}

/**
 * Resolves one OSM preset icon name to something drawable, or null if nothing
 * in either pack answers to it.
 *
 * Prefers maki, since that is what the basemap's own POI badges are cut from.
 * Returning null rather than a guess is what lets `resolvePresetIcon` keep
 * looking — a guess would draw a pin and look like an answer.
 */
export function resolveIconName(presetIcon: string): ResolvedIcon | null {
  if (!presetIcon || presetIcon === 'maki-marker' || presetIcon === 'maki-circle') return null

  // Already a lucide-compatible name (no prefix)
  if (!ICON_PACK_PREFIX.test(presetIcon)) return { icon: presetIcon, iconPack: 'lucide' }

  const stripped = presetIcon.replace(ICON_PACK_PREFIX, '')

  if (presetIcon.startsWith('maki-')) {
    const name = makiName(stripped)
    return name ? { icon: name, iconPack: 'maki' } : null
  }

  // Non-maki icon packs (temaki, iD, fas, roentgen): the hand-written map first,
  // since it is where a deliberate substitution goes.
  const fallback = nonMakiFallbackMap[presetIcon]
  if (fallback) {
    if (fallback.iconPack !== 'maki') return fallback
    const name = makiName(fallback.icon)
    if (name) return { icon: name, iconPack: 'maki' }
  }

  // Then the name itself — the packs often agree, modulo the hyphen.
  const direct = makiName(stripped)
  if (direct) return { icon: direct, iconPack: 'maki' }

  const lucideMatch = makiToLucideMap[`maki-${stripped}`]
  if (lucideMatch) return { icon: lucideMatch, iconPack: 'lucide' }

  return null
}

/**
 * Resolves an OSM preset icon to the best available icon for rendering.
 *
 * Kept for callers that have an icon name and no preset to go with it. Prefer
 * `resolvePresetIcon`, which can fall back on the preset's own family instead
 * of on a pin.
 */
export function resolveIcon(presetIcon: string): ResolvedIcon {
  return resolveIconName(presetIcon) ?? CATEGORY_FALLBACK_ICON.default
}

/**
 * The glyph a category falls back to, matching what the basemap draws for the
 * same family of places. The last resort, and the only place a pin is a
 * legitimate answer: `default` is genuinely "we do not know what this is".
 */
const CATEGORY_FALLBACK_ICON: Record<PlaceCategory, ResolvedIcon> = {
  food_and_drink: { icon: 'restaurant', iconPack: 'maki' },
  education: { icon: 'school', iconPack: 'maki' },
  medical: { icon: 'hospital', iconPack: 'maki' },
  sport_and_leisure: { icon: 'pitch', iconPack: 'maki' },
  store: { icon: 'shop', iconPack: 'maki' },
  arts_and_entertainment: { icon: 'attraction', iconPack: 'maki' },
  commercial_services: { icon: 'commercial', iconPack: 'maki' },
  park: { icon: 'park', iconPack: 'maki' },
  default: { icon: 'marker', iconPack: 'maki' },
}

/** `amenity/restaurant/mexican` → `amenity/restaurant`, `amenity`. */
function presetAncestors(presetId: string): string[] {
  const parts = presetId.split('/')
  const out: string[] = []
  for (let n = parts.length - 1; n >= 1; n--) out.push(parts.slice(0, n).join('/'))
  return out
}

/**
 * The glyph for a preset, which is guaranteed to be one the client can draw.
 *
 * Four steps, most specific first, because the iD schema draws on icon packs we
 * do not ship and roughly half of its presets name one:
 *
 *   1. the preset's own icon;
 *   2. the icon of the nearest ancestor preset — a cuisine has none of its own,
 *      but `amenity/restaurant` above it does, and a plate of food is a far
 *      better answer for a taqueria than a pin;
 *   3. the preset's own tag values, which are OSM's vocabulary and therefore
 *      very often Maki's too (`amenity/police` → `police`);
 *   4. the category's glyph, which is what the basemap draws for that family.
 *
 * Only step 4 can produce a pin, and only for `default`.
 */
export function resolvePresetIcon(
  presetId: string,
  presetIcon?: string,
  category: PlaceCategory = getPlaceCategory(presetId),
): ResolvedIcon {
  const own = presetIcon && resolveIconName(presetIcon)
  if (own) return own

  for (const ancestor of presetAncestors(presetId)) {
    const inherited = resolveIconName(getPresetById(ancestor)?.icon ?? '')
    if (inherited) return inherited
  }

  // Most specific tag value first: `shop/car_repair` is a car repair shop
  // before it is a shop.
  for (const value of presetId.split('/').slice(1).reverse()) {
    const name = makiName(value)
    if (name) return { icon: name, iconPack: 'maki' }
  }

  return CATEGORY_FALLBACK_ICON[category] ?? CATEGORY_FALLBACK_ICON.default
}

// Track icons that resolve to generic fallbacks
const loggedMissingIcons = new Set<string>()

/**
 * Builds a PlaceIcon from an OSM preset match result.
 */
export function buildPlaceIcon(presetMatch: MatchResult | null): PlaceIcon | undefined {
  if (!presetMatch?.preset) return undefined

  const presetId = presetMatch.preset.id
  const category = getPlaceCategory(presetId)
  const { icon, iconPack } = resolvePresetIcon(presetId, presetMatch.preset.icon, category)

  // Landing on the category's own glyph means nothing in the preset tree named
  // one we could draw. Harmless — that glyph is the basemap's answer for the
  // family — but worth knowing about, since a specific icon is always better.
  if (icon === CATEGORY_FALLBACK_ICON[category]?.icon && !loggedMissingIcons.has(presetId)) {
    loggedMissingIcons.add(presetId)
    logWarn(
      `No drawable icon for preset "${presetId}" (raw: ${presetMatch.preset.icon || 'none'}). ` +
        `Falling back to the "${category}" glyph "${icon}".`,
    )
  }

  return { category, icon, iconPack, presetId }
}
