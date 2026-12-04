/**
 * A user's map style: a palette of named colours, turned into the same theme
 * overlay the built-in styles are written as.
 */
import type { MapStyleColors, MapStylePalette } from '@/types/map-style.types'
import type { MapStyleId } from '@/types/map.types'
import { hslToHex, parseColorToHsl } from '@/lib/color/color-tint'
import type { FlavorId } from './tokens'
import { parseColor } from './poi-badge'
import { roadColors } from './road-markings'
import {
  buildings,
  labels,
  land,
  roads,
  themeSky,
  themeTokens,
  themeTypography,
  withAlpha,
  type MapTheme,
  type Typography,
} from './themes'

const FLAVORS: FlavorId[] = ['light', 'dark']
const HALO_OPACITY = 0.9
const OCEAN_DEPTHS = [200, 1000, 2000, 3000, 4000, 5000, 6000, 8000]
/** Garamond sets small beside Geist at the same size; the chart style scales it the same way. */
const FONT_SCALE: Partial<Record<MapStylePalette['font'], number>> = { 'EB Garamond': 1.12 }

const perFlavor = <T>(of: (flavor: FlavorId) => T) => ({ light: of('light'), dark: of('dark') })

function typography(palette: MapStylePalette): Typography | undefined {
  if (palette.font === 'Geist' && !palette.uppercaseRoadLabels) return undefined
  return {
    family: palette.font,
    textScale: FONT_SCALE[palette.font],
    roadLabels: palette.uppercaseRoadLabels
      ? { transform: 'uppercase', letterSpacing: 0.06 }
      : { transform: 'none', letterSpacing: 0 },
  }
}

export function themeFromPalette(palette: MapStylePalette): MapTheme {
  const c = (flavor: FlavorId) => palette[flavor]
  return {
    tokens: perFlavor(f => ({
      ...land(c(f).land),
      ...roads(c(f).roads),
      ...buildings(c(f).buildings),
      ...labels({ ...c(f).labels, halo: withAlpha(c(f).labels.halo, HALO_OPACITY) }),
      poi_halo: withAlpha(c(f).labels.halo, HALO_OPACITY),
    })),
    sky: perFlavor(f => ({ 'sky-color': c(f).street.sky, 'horizon-color': c(f).land.ground, 'fog-color': c(f).land.ground })),
    roadSurface: perFlavor(f => ({ asphalt: c(f).street.asphalt, kerb: c(f).street.kerb })),
    globe: perFlavor(f => ({
      shelf: c(f).land.water,
      depth: OCEAN_DEPTHS.map((d, i): [number, string] => [d, shade(c(f).land.water, -2 * (i + 1))]),
    })),
    buildingPastels: { light: [], dark: [] },
    buildingTint: { light: 0, dark: 0 },
    typography: typography(palette),
  }
}

export function toHex(color: string): string {
  const [r, g, b] = parseColor(color)
  return `#${[r, g, b].map(v => Math.round(v).toString(16).padStart(2, '0')).join('')}`
}

/** A colour moved along the lightness axis by `delta` percentage points. */
function shade(color: string, delta: number): string {
  const hsl = parseColorToHsl(toHex(color))!
  return hslToHex(hsl.h, hsl.s, Math.min(100, Math.max(0, hsl.l + delta)))
}

/** A style's colours as a palette, to start a new style from one already on the map. */
export function paletteFromStyle(style: MapStyleId): MapStylePalette {
  const colors = (flavor: FlavorId): MapStyleColors => {
    const k = themeTokens(style, flavor)
    const surface = roadColors(flavor, style)
    const hex = (key: string) => toHex(k[key])
    return {
      land: {
        ground: hex('background_background_color'),
        urban: hex('residential_fill_color'),
        commercial: hex('commercial_fill_color'),
        industrial: hex('industrial_fill_color'),
        grass: hex('grass_fill_color'),
        wood: hex('wood_fill_color'),
        water: hex('water_fill_color'),
        shallows: hex('water_intermittent_fill_color'),
        sand: hex('sand_fill_color'),
        pitch: hex('stadium_fill_color'),
        pitchEdge: hex('stadium_outline_color'),
        cemetery: hex('cemetery_fill_color'),
        school: hex('school_fill_color'),
        hospital: hex('hospital_fill_color'),
        airport: hex('airport_zone_fill_color'),
        pier: hex('pier_fill_color'),
      },
      roads: {
        highway: hex('road_highway'),
        highwayCasing: hex('road_highway_casing'),
        major: hex('road_major'),
        majorCasing: hex('road_major_casing'),
        minor: hex('road_minor'),
        minorCasing: hex('road_minor_casing'),
        path: hex('path_surface'),
        pathCasing: hex('path_casing'),
        rail: hex('major_rail_line_color'),
      },
      buildings: {
        roof: hex('building_3d_fill_extrusion_color'),
        edge: hex('building_roof_edge'),
        flat: hex('building_fill_color'),
      },
      labels: {
        strong: hex('label_ink_strong'),
        muted: hex('label_ink_muted'),
        road: hex('label_ink_road'),
        halo: hex('label_halo'),
        water: hex('river_labels_text_color'),
        waterHalo: hex('river_labels_text_halo_color'),
      },
      street: {
        asphalt: toHex(surface.asphalt),
        kerb: toHex(surface.kerb),
        sky: toHex(String(themeSky(style, flavor)['sky-color'])),
      },
    }
  }
  const type = themeTypography(style)
  return {
    light: colors('light'),
    dark: colors('dark'),
    font: type?.family ?? 'Geist',
    uppercaseRoadLabels: type?.roadLabels?.transform === 'uppercase',
  }
}

function luminance(color: string): number {
  const [r, g, b] = parseColor(color).slice(0, 3).map(v => {
    const c = v / 255
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** WCAG contrast ratio, from 1 to 21. */
export function contrast(a: string, b: string): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x)
  return (hi + 0.05) / (lo + 0.05)
}

type LabelKey = keyof MapStyleColors['labels']

export interface LabelCheck {
  label: LabelKey
  /** The colour the label is read against. */
  over: string
  minimum: number
}

/** Each label colour against what it sits on, and how much contrast it needs to stay readable. */
export function labelChecks(colors: MapStyleColors): LabelCheck[] {
  return [
    { label: 'strong', over: colors.land.ground, minimum: 4.5 },
    { label: 'muted', over: colors.land.ground, minimum: 3 },
    { label: 'road', over: colors.roads.minor, minimum: 2.5 },
    { label: 'water', over: colors.land.water, minimum: 3 },
  ]
}

/** The labels that blend into what they sit on. */
export function illegibleLabels(colors: MapStyleColors): LabelKey[] {
  return labelChecks(colors)
    .filter(c => contrast(colors.labels[c.label], c.over) < c.minimum)
    .map(c => c.label)
}

/** The palette with every illegible label darkened or lightened, away from what it sits on, until it reads. */
export function withLegibleLabels(colors: MapStyleColors): MapStyleColors {
  const fixed = { ...colors.labels }
  for (const check of labelChecks(colors)) {
    const away = luminance(check.over) > 0.18 ? -1 : 1
    let color = fixed[check.label]
    for (let step = 0; step < 50 && contrast(color, check.over) < check.minimum; step++) color = shade(color, 2 * away)
    fixed[check.label] = color
  }
  return { ...colors, labels: fixed }
}

/** Both flavors made legible. */
export function legiblePalette(palette: MapStylePalette): MapStylePalette {
  return { ...palette, ...Object.fromEntries(FLAVORS.map(f => [f, withLegibleLabels(palette[f])])) }
}
