import makiIconNames from '@mapbox/maki/layouts/all.json'
import type { PlaceCategory } from '../../types/place.types'

// ─── Category palette ────────────────────────────────────────────────────────

export interface PlaceCategoryDefinition {
  id: PlaceCategory
  label: string
  /** HSL / hex colors for light and dark map/UI themes */
  colors: { light: string; dark: string }
}

/**
 * Single source of truth for every PlaceCategory: its display label and
 * theme-aware colors.  Consumed by the server for icon resolution and
 * served to the client via GET /search/categories/palette so the client
 * never has to hard-code these values.
 */
export const categoryPalette: PlaceCategoryDefinition[] = [
  { id: 'food_and_drink',         label: 'Food & Drink',          colors: { light: '#FF9933',            dark: '#FBCB6A' } },
  { id: 'education',              label: 'Education',             colors: { light: 'hsl(30, 50%, 38%)',  dark: 'hsl(30, 50%, 70%)' } },
  { id: 'medical',                label: 'Medical',               colors: { light: 'hsl(0, 90%, 60%)',   dark: 'hsl(0, 70%, 70%)' } },
  { id: 'sport_and_leisure',      label: 'Sport & Leisure',       colors: { light: 'hsl(190, 75%, 38%)', dark: 'hsl(190, 60%, 70%)' } },
  { id: 'store',                  label: 'Store',                 colors: { light: 'hsl(210, 75%, 53%)', dark: 'hsl(210, 70%, 75%)' } },
  { id: 'arts_and_entertainment', label: 'Arts & Entertainment',  colors: { light: 'hsl(320, 85%, 60%)', dark: 'hsl(320, 70%, 75%)' } },
  { id: 'commercial_services',    label: 'Commercial Services',   colors: { light: 'hsl(250, 75%, 60%)', dark: 'hsl(260, 70%, 75%)' } },
  { id: 'park',                   label: 'Park & Nature',         colors: { light: 'hsl(110, 70%, 28%)', dark: 'hsl(110, 55%, 65%)' } },
  { id: 'default',                label: 'Other',                 colors: { light: 'hsl(210, 20%, 43%)', dark: 'hsl(210, 20%, 70%)' } },
]

const categoryPaletteMap = new Map(categoryPalette.map(c => [c.id, c]))

/** Convenience: get the color for a category by theme */
export function getCategoryColor(category: PlaceCategory, theme: 'light' | 'dark'): string {
  return categoryPaletteMap.get(category)?.colors[theme]
    ?? categoryPaletteMap.get('default')!.colors[theme]
}

// ─── Category rules ───────────────────────────────────────────────────────────

/**
 * Maps OSM preset ID prefixes to place categories.
 * Order matters — more specific prefixes should come first.
 */
const categoryRules: Array<{ match: (presetId: string) => boolean; category: PlaceCategory }> = [
  // Park-like (must come before sport_and_leisure to catch leisure/park etc.)
  {
    match: (id) =>
      id.startsWith('leisure/park') ||
      id.startsWith('leisure/garden') ||
      id.startsWith('leisure/nature_reserve') ||
      id.startsWith('leisure/picnic_table') ||
      id.startsWith('leisure/firepit') ||
      id.startsWith('tourism/picnic_site') ||
      id.startsWith('amenity/bench') ||
      id.startsWith('amenity/shelter') ||
      id.startsWith('amenity/drinking_water') ||
      id.startsWith('amenity/fountain') ||
      id.startsWith('natural/'),
    category: 'park',
  },

  // Food & Drink
  {
    match: (id) =>
      id.startsWith('amenity/restaurant') ||
      id.startsWith('amenity/cafe') ||
      id.startsWith('amenity/bar') ||
      id.startsWith('amenity/pub') ||
      id.startsWith('amenity/fast_food') ||
      id.startsWith('amenity/food_court') ||
      id.startsWith('amenity/ice_cream') ||
      id.startsWith('amenity/biergarten'),
    category: 'food_and_drink',
  },

  // Education
  {
    match: (id) =>
      id.startsWith('amenity/school') ||
      id.startsWith('amenity/university') ||
      id.startsWith('amenity/college') ||
      id.startsWith('amenity/library') ||
      id.startsWith('amenity/public_bookcase') ||
      id.startsWith('amenity/kindergarten') ||
      id.startsWith('amenity/childcare') ||
      id.startsWith('amenity/language_school') ||
      id.startsWith('amenity/music_school') ||
      id.startsWith('amenity/driving_school'),
    category: 'education',
  },

  // Medical
  {
    match: (id) =>
      id.startsWith('amenity/hospital') ||
      id.startsWith('amenity/pharmacy') ||
      id.startsWith('amenity/clinic') ||
      id.startsWith('amenity/doctors') ||
      id.startsWith('amenity/dentist') ||
      id.startsWith('amenity/veterinary') ||
      id.startsWith('healthcare/'),
    category: 'medical',
  },

  // Bicycle infrastructure (before general sport_and_leisure)
  {
    match: (id) =>
      id.startsWith('amenity/bicycle_parking') ||
      id.startsWith('amenity/bicycle_repair_station') ||
      id.startsWith('amenity/bicycle_rental') ||
      id.startsWith('amenity/vending_machine/bicycle') ||
      id.startsWith('shop/bicycle'),
    category: 'sport_and_leisure',
  },

  // Sport & Leisure
  {
    match: (id) =>
      id.startsWith('leisure/') ||
      id.startsWith('sport/') ||
      id.startsWith('amenity/swimming_pool') ||
      id.startsWith('amenity/gym'),
    category: 'sport_and_leisure',
  },

  // Stores (food & drink stores + general shops)
  {
    match: (id) =>
      id.startsWith('shop/') ||
      id.startsWith('amenity/marketplace'),
    category: 'store',
  },

  // Transport (bus stops, train stations, etc.) → commercial_services category
  {
    match: (id) =>
      id === 'railway' ||
      id.startsWith('railway/') ||
      id.startsWith('public_transport/') ||
      id === 'highway' ||
      id.startsWith('highway/bus_stop') ||
      id.startsWith('aeroway/'),
    category: 'commercial_services',
  },

  // Commercial Services, Motorist, Lodging (must come before tourism catch-all)
  {
    match: (id) =>
      id.startsWith('office/') ||
      id.startsWith('amenity/bank') ||
      id.startsWith('amenity/atm') ||
      id.startsWith('amenity/bureau_de_change') ||
      id.startsWith('amenity/car_rental') ||
      id.startsWith('amenity/car_wash') ||
      id.startsWith('amenity/fuel') ||
      id.startsWith('amenity/charging_station') ||
      id.startsWith('amenity/parking') ||
      id.startsWith('amenity/toilets') ||
      id.startsWith('amenity/shower') ||
      id.startsWith('internet_access') ||
      id.startsWith('tourism/hotel') ||
      id.startsWith('tourism/motel') ||
      id.startsWith('tourism/hostel') ||
      id.startsWith('tourism/guest_house') ||
      id.startsWith('tourism/camp_site') ||
      id.startsWith('tourism/caravan_site') ||
      id.startsWith('tourism/information'),
    category: 'commercial_services',
  },

  // Arts, Entertainment, Historic, Tourism (catch-all for remaining tourism)
  {
    match: (id) =>
      id.startsWith('tourism/') ||
      id.startsWith('historic/') ||
      id.startsWith('amenity/theatre') ||
      id.startsWith('amenity/cinema') ||
      id.startsWith('amenity/arts_centre') ||
      id.startsWith('amenity/nightclub') ||
      id.startsWith('amenity/casino') ||
      id.startsWith('amenity/community_centre'),
    category: 'arts_and_entertainment',
  },
]

export function getPlaceCategory(presetId: string): PlaceCategory {
  for (const rule of categoryRules) {
    if (rule.match(presetId)) {
      return rule.category
    }
  }
  return 'default'
}
