/**
 * The transit network's layers as the native apps add them at runtime (`docs/native/features/15-transit.md`,
 * "How to draw the network"): the web's own builders run once with placeholders in the parts each app fills,
 * plus what each basemap variant decides about them, read off that style with the web's own rules.
 */
import { ELEVATION_PROFILE, STATION_ANCHOR, STATION_HEIGHT } from '@/lib/map-elevation/elevated-lines'
import { layerGroups } from '@/lib/map-style/layer-groups'
import { isTransitPoi } from '@/lib/map-style/transit-poi.mjs'
import { firstLabelLayerId } from './anchors'
import { ACTS_MAX_ROUTES, BANDS, FERRY_LINE, HEX_BIT, actsFilterExpr, labelFontFor, labelPaintFor } from './expressions'
import { OCCLUDED_OPACITY } from './isolation'
import { BASEMAP_FERRY_LAYERS, ROUTE_CLICK_LAYERS, STOP_CLICK_LAYERS, SRC_STATIONS } from './layer-ids'
import { MAX_KEPT, MAX_MOUNTED } from './mounts'
import { feedRibbonLayers, type FerryPaint } from './ribbon-layers'
import { LABEL_FONT, symbolLayers } from './symbol-layers'

/** A string that is exactly one of these is replaced by the value; `{feed}` is also replaced inside strings. */
export const PLACEHOLDERS = {
  feed: '{feed}',
  width: '{w}',
  opacity: '{o}',
  ferryColor: '{ferryColor}',
  ferryWidth: '{ferryWidth}',
  ferryDasharray: '{ferryDasharray}',
  ferryOpacity: '{ferryOpacity}',
  labelFont: '{labelFont}',
  labelColor: '{labelColor}',
  labelHalo: '{labelHalo}',
  labelHaloWidth: '{labelHaloWidth}',
} as const

const FERRY: FerryPaint = {
  color: PLACEHOLDERS.ferryColor,
  width: PLACEHOLDERS.ferryWidth,
  dasharray: PLACEHOLDERS.ferryDasharray,
  opacity: PLACEHOLDERS.ferryOpacity,
}

/** Fills `template`'s placeholders: whole-string ones by value, `{feed}` inside any string. */
export function fillPlaceholders(template: unknown, values: Record<string, unknown>): unknown {
  if (typeof template === 'string') {
    if (template in values) return values[template]
    return template.includes(PLACEHOLDERS.feed) ? template.split(PLACEHOLDERS.feed).join(String(values[PLACEHOLDERS.feed])) : template
  }
  if (Array.isArray(template)) return template.map(item => fillPlaceholders(item, values))
  if (template && typeof template === 'object') {
    return Object.fromEntries(Object.entries(template).map(([key, value]) => [key, fillPlaceholders(value, values)]))
  }
  return template
}

/** Where a style puts the network and how it letters it. */
export function portolanTheme(layers: any[]) {
  const ferry = layers.find(l => BASEMAP_FERRY_LAYERS.includes(l.id))
  const buildings = layers.some(l => l.id === layerGroups.building3d) ? layerGroups.building3d : null
  const labels = labelPaintFor(layers)
  return {
    labelFont: labelFontFor(layers, LABEL_FONT),
    labelColor: labels['text-color'],
    labelHalo: labels['text-halo-color'],
    labelHaloWidth: labels['text-halo-width'],
    ferry: {
      color: ferry?.paint?.['line-color'] ?? FERRY_LINE.color,
      width: ferry?.paint?.['line-width'] ?? FERRY_LINE.width,
      dasharray: ferry?.paint?.['line-dasharray'] ?? FERRY_LINE.dasharray,
      opacity: FERRY_LINE.opacity,
    },
    buildings,
    labelsBefore: firstLabelLayerId(layers) ?? null,
    ghostBefore: buildings ? (firstLabelLayerId(layers, buildings) ?? null) : null,
  }
}

/** The weekdays and hours whose `actsFilterExpr` the apps' port is checked against. */
const ACTS_SAMPLES: [day: number, hour: number][] = [
  [0, 0], [0, 3], [1, 7], [2, 11], [3, 16], [4, 23], [5, 12], [6, 5],
]

/** `day` 0 is Monday, as Portolan counts. */
function sampleDate(day: number, hour: number): Date {
  return new Date(2026, 0, 5 + day, hour, 30)
}

export function portolanLayersFile(variants: Record<string, any[]>) {
  return {
    placeholders: PLACEHOLDERS,
    ribbons: feedRibbonLayers(PLACEHOLDERS.feed, { w: PLACEHOLDERS.width, o: PLACEHOLDERS.opacity }, true, FERRY),
    symbols: symbolLayers({
      source: SRC_STATIONS,
      mapbox: false,
      anchorOffsets: true,
      labelFont: PLACEHOLDERS.labelFont as unknown as string[],
      labelPaint: {
        'text-color': PLACEHOLDERS.labelColor,
        'text-halo-color': PLACEHOLDERS.labelHalo,
        'text-halo-width': PLACEHOLDERS.labelHaloWidth,
      },
    }),
    stationSource: SRC_STATIONS,
    stopClickLayers: STOP_CLICK_LAYERS,
    routeClickLayers: ROUTE_CLICK_LAYERS,
    /** `elevateLines` in deck view: the ribbons' profile and the station symbols' height and anchor. */
    elevation: { profile: ELEVATION_PROFILE, stationHeight: STATION_HEIGHT, stationAnchor: STATION_ANCHOR },
    /** While the network draws the stops, each POI layer's own filter also takes this clause. */
    transitPoi: { layers: layerGroups.poi, hide: ['!', isTransitPoi()] },
    constants: {
      occludedOpacity: OCCLUDED_OPACITY,
      maxMounted: MAX_MOUNTED,
      maxKept: MAX_KEPT,
      bands: BANDS,
      actsStride: 43,
      actsMaxRoutes: ACTS_MAX_ROUTES,
      hexBit: HEX_BIT,
    },
    actsSamples: ACTS_SAMPLES.map(([day, hour]) => ({ day, hour, filter: actsFilterExpr(sampleDate(day, hour)) })),
    ...dedupedThemes(variants),
  }
}

/** Variants mostly letter alike, so each distinct theme is listed once and variants name theirs by index. */
function dedupedThemes(variants: Record<string, any[]>) {
  const themes: ReturnType<typeof portolanTheme>[] = []
  const seen = new Map<string, number>()
  const variantThemes: Record<string, number> = {}
  for (const [key, layers] of Object.entries(variants)) {
    const theme = portolanTheme(layers)
    const id = JSON.stringify(theme)
    if (!seen.has(id)) seen.set(id, themes.push(theme) - 1)
    variantThemes[key] = seen.get(id)!
  }
  return { themes, variantThemes }
}
