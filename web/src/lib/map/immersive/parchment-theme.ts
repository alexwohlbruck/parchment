import type { DeepMutable, ImmersiveMapSettingsData } from '@artembobkin/immersive-map'
import type { PlaceCategoryId } from '@/lib/map-style/tokens'
import type { Typography } from '@/lib/map-style/themes'
import type { GlobePalette } from '@/lib/map-style/globe-layers'
import { cssColorToRgba, mixRgba, rgbOf, type Rgb, type Rgba } from '@/lib/map/immersive/rgba'

type SettingsDraft = DeepMutable<ImmersiveMapSettingsData>

/** What Parchment's MapLibre style is drawn from, for one map style and flavor. */
export interface ParchmentLook {
  tokens: Record<string, string>
  sky: Record<string, string | number>
  categoryColors: Record<PlaceCategoryId, string>
  /** The colour cast shadows take, 0...1. */
  shadowColor?: readonly [number, number, number]
  typography?: Typography
  globe?: GlobePalette
}

/** A thin rim of air round the globe, as the MapLibre globe has, rather than a haze over it. */
const ATMOSPHERE = { intensity: 0.6, thickness: { 2: 1.2, 6: 0.2 } }

/** The engine's biomes, each drawn in the colour of the nearest of the MapLibre globe's. */
const BIOMES = {
  tropicalMoistForest: 'rainforest',
  tropicalDryForest: 'dry_forest',
  tropicalConiferForest: 'forest',
  temperateBroadleafForest: 'forest',
  temperateConiferForest: 'boreal',
  borealForest: 'boreal',
  tropicalGrassland: 'savanna',
  temperateGrassland: 'grassland',
  floodedGrassland: 'grassland',
  montaneGrassland: 'grassland',
  tundra: 'tundra',
  mediterraneanScrub: 'scrub',
  desert: 'desert',
  mangrove: 'rainforest',
  forestCover: 'forest',
  farmlandCover: 'grassland',
  barrenCover: 'desert',
} as const

/** District names in spaced capitals, as the MapLibre style sets them. */
const DISTRICT_LETTER_SPACING_EM = 0.12

/** The engine's labels against the MapLibre style's, which sets names smaller and denser. */
const LABEL_SCALE = { city: 0.8, town: 0.85, district: 0.85, country: 0.85, region: 0.85, poi: 0.65, water: 0.9, road: 0.8 } as const

/** How much of the shadow colour's hue the shadowed light takes on. */
const SHADOW_TINT_AMOUNT = 0.25
/** Cast shadows as faint as the MapLibre map's, by engine zoom. */
const SHADOW_STRENGTH = { 14: 0, 15: 0.15 }

/**
 * The engine darkens shadowed ground by a strength and casts it with a
 * near-white multiplier, where MapLibre takes the shadow's colour itself; so
 * keep the colour's hue and let the engine's strength do the darkening.
 */
export function shadowTint(color: readonly [number, number, number]): Rgb {
  const brightest = Math.max(...color, 1e-6)
  return color.map(channel => 1 - (1 - channel / brightest) * SHADOW_TINT_AMOUNT) as Rgb
}

/** A token's colour; tint markers such as `@@tint-plate:` are dropped for the colour they wrap. */
function tokenColor(tokens: Record<string, string>, name: string, fallback: Rgba): Rgba {
  const value = tokens[name]?.replace(/^@@[\w-]+:/, '')
  return (value && cssColorToRgba(value)) || fallback
}

function cssRgb(value: string | number | undefined, fallback: Rgb): Rgb {
  const rgba = typeof value === 'string' ? cssColorToRgba(value) : null
  return rgba ? rgbOf(rgba) : fallback
}

/**
 * Paints ImmersiveMap's Protomaps theme and air in Parchment's colours: the
 * same land cover, roads, buildings, label inks and POI category colours, so
 * the two engines read as one map. What the engine has no slot for (building
 * colour tints, road surface by zoom, typefaces) stays the engine's own.
 */
export function applyParchmentLook(draft: SettingsDraft, look: ParchmentLook) {
  const theme = draft.mapStyle.theme
  const color = (name: string, fallback: Rgba = [0.5, 0.5, 0.5, 1]) => tokenColor(look.tokens, name, fallback)

  const land = color('background_background_color')
  const grass = color('grass_fill_color')
  const wood = color('wood_fill_color')
  const water = color('water_fill_color')
  const layers = theme.layers
  layers.land = land
  layers.water = water
  layers.wood = wood
  layers.grass = grass
  layers.park = grass
  layers.farmland = mixRgba(grass, land, 0.6)
  layers.wetland = mixRgba(grass, water, 0.35)
  layers.ice = color('glacier_fill_color')
  layers.sand = color('sand_fill_color')
  layers.residential = color('residential_fill_color')
  layers.industrial = color('industrial_fill_color')
  layers.boundary = color('country_border_line_color')
  layers.aeroway = color('aeroway_line_color')

  const roads = layers.roads
  roads.motorway = roads.trunk = color('road_highway')
  roads.primary = roads.secondary = roads.tertiary = color('road_major')
  roads.minor = roads.service = color('road_minor')
  roads.path = color('path_surface')
  roads.rail = color('major_rail_line_color')
  roads.casing = color('road_major_casing')

  theme.features.buildingFillColor = color('building_3d_fill_extrusion_color')
  theme.features.buildingEdgeRadius = 0

  const halo = rgbOf(color('label_halo'))
  const strong = rgbOf(color('label_ink_strong'))
  const muted = rgbOf(color('label_ink_muted'))
  const labels = theme.labels
  for (const kind of ['city', 'town'] as const) Object.assign(labels[kind], { fillColor: strong, strokeColor: halo })
  for (const kind of ['district', 'country', 'region'] as const) Object.assign(labels[kind], { fillColor: muted, strokeColor: halo })
  const roadType = look.typography?.roadLabels
  Object.assign(labels.road, {
    fillColor: rgbOf(color('label_ink_road')),
    strokeColor: halo,
    uppercased: roadType?.transform === 'uppercase',
    letterSpacingEm: roadType?.letterSpacing ?? 0,
  })
  Object.assign(labels.district, { uppercased: true, letterSpacingEm: DISTRICT_LETTER_SPACING_EM })
  for (const [kind, scale] of Object.entries(LABEL_SCALE) as [keyof typeof LABEL_SCALE, number][]) {
    labels[kind].sizePoints *= scale
  }
  Object.assign(labels.water, {
    fillColor: rgbOf(color('river_labels_text_color')),
    strokeColor: rgbOf(color('river_labels_text_halo_color')),
  })

  const category = (id: PlaceCategoryId) => rgbOf(cssColorToRgba(look.categoryColors[id]) ?? [0.4, 0.45, 0.5, 1])
  Object.assign(labels.poi, { fillColor: category('default'), strokeColor: halo })
  labels.poiCategories = {
    food: category('food_and_drink'),
    coffee: category('food_and_drink'),
    bar: category('food_and_drink'),
    shop: category('store'),
    hotel: category('commercial_services'),
    health: category('medical'),
    education: category('education'),
    culture: category('arts_and_entertainment'),
    leisure: category('sport_and_leisure'),
    transport: rgbOf(color('poi_transit_plate')),
    civic: category('default'),
    worship: category('default'),
  }

  if (look.globe) {
    const biomes = layers.biomes
    for (const [slot, biome] of Object.entries(BIOMES) as [keyof typeof BIOMES, string][]) {
      const rgba = cssColorToRgba(look.globe.biome[biome] ?? '')
      if (rgba) biomes[slot] = rgba
    }
    const [, ocean] = look.globe.depth[Math.floor(look.globe.depth.length / 2)] ?? [0, look.globe.shelf]
    theme.globeLayers = { ...layers, water: cssColorToRgba(ocean) ?? layers.water }
    Object.assign(draft.scene.atmosphere, ATMOSPHERE)
  }

  const fog = draft.scene.fog
  fog.skyColor = cssRgb(look.sky['sky-color'], fog.skyColor as Rgb)
  fog.horizonColor = cssRgb(look.sky['horizon-color'], fog.horizonColor as Rgb)
  draft.scene.shadows.strength = { ...SHADOW_STRENGTH }
  if (look.shadowColor) draft.scene.shadows.tint = shadowTint(look.shadowColor)
}

const RAD = Math.PI / 180
/** Below this the sun casts no shadow worth drawing, as on the MapLibre map at dusk. */
export const SUN_SHADOW_MIN_ALTITUDE = 2 * RAD

/** The engine's light vector, east/north/up toward the sun, from a compass azimuth and an altitude in radians. */
export function sunLightDirection(azimuth: number, altitude: number): [number, number, number] {
  const lifted = Math.max(altitude, SUN_SHADOW_MIN_ALTITUDE)
  return [Math.sin(azimuth) * Math.cos(lifted), Math.cos(azimuth) * Math.cos(lifted), Math.sin(lifted)]
}
