/**
 * Resolving a style choice against the data: which categories get which
 * colour, where the class breaks fall, what range a size scale covers. The
 * result is stored on the layer, so drawing it never needs the data again.
 */
import type { Feature } from 'geojson'
import type {
  CanvasClassMethod,
  CanvasColorBy,
  CanvasDataRender,
  CanvasDataStyle,
  CanvasSizeBy,
} from '@/types/canvas.types'
import { classBreaks } from './classify'
import {
  CATEGORY_PALETTE,
  DEFAULT_PALETTE,
  DEFAULT_RAMP,
  OTHER_COLOR,
  findRamp,
  sampleRamp,
} from './color-ramps'
import {
  isCategorical,
  isGraduatable,
  numericValues,
  profileProperties,
  rankMeasures,
  type PropertyProfile,
} from './property-profile'

export const DEFAULT_CLASSES = 5
export const MIN_CLASSES = 3
export const MAX_CLASSES = 7
export const DEFAULT_SIZE_RANGE: [number, number] = [4, 24]

type CategoryColorBy = Extract<CanvasColorBy, { kind: 'category' }>
type ValueColorBy = Extract<CanvasColorBy, { kind: 'value' }>

/**
 * The most common values each get a palette colour; the rest share "Other".
 * Colours already chosen for a value are kept, so editing one survives a
 * re-pick of the same property.
 */
export function categoryColorBy(
  features: Feature[],
  property: string,
  previous?: CanvasColorBy | null,
): CategoryColorBy {
  const profile = profileProperties(features).find(p => p.name === property)
  const kept =
    previous?.kind === 'category' && previous.property === property
      ? new Map(previous.categories.map(c => [c.value, c.color]))
      : new Map<string, string>()
  const top = (profile?.values ?? []).slice(0, CATEGORY_PALETTE.length)
  return {
    kind: 'category',
    property,
    palette: DEFAULT_PALETTE,
    categories: top.map(({ value }, i) => ({
      value,
      color: kept.get(value) ?? CATEGORY_PALETTE[i],
    })),
    otherColor:
      previous?.kind === 'category' ? previous.otherColor : OTHER_COLOR,
    hasOther: (profile?.distinct ?? 0) > top.length,
  }
}

export function valueColorBy(
  features: Feature[],
  property: string,
  options: {
    ramp?: string
    method?: CanvasClassMethod
    classes?: number
  } = {},
): ValueColorBy {
  const ramp = options.ramp ?? DEFAULT_RAMP
  const method = options.method ?? 'quantile'
  const breaks = classBreaks(
    numericValues(features, property),
    method,
    options.classes ?? DEFAULT_CLASSES,
  )
  return {
    kind: 'value',
    property,
    ramp,
    method,
    breaks,
    colors: sampleRamp(findRamp(ramp), Math.max(1, breaks.length - 1)),
  }
}

export function sizeBy(features: Feature[], property: string): CanvasSizeBy {
  const values = numericValues(features, property)
  const min = values.length ? Math.min(...values) : 0
  const max = values.length ? Math.max(...values) : 0
  return { property, domain: [min, max], range: DEFAULT_SIZE_RANGE }
}

/** The column a graduated style would pick: a telling measure first. */
export function pickMeasure(
  profiles: PropertyProfile[],
  featureCount: number,
): PropertyProfile | undefined {
  return rankMeasures(profiles).find(p => isGraduatable(p, featureCount))
}

export function pickCategory(
  profiles: PropertyProfile[],
  featureCount: number,
): PropertyProfile | undefined {
  return profiles.find(p => isCategorical(p, featureCount))
}

/**
 * The colouring a new layer starts with, as Felt picks one: a numeric column
 * with a real spread is graduated, a short list of repeated values is
 * categorical, and anything else stays a single colour. A heatmap has its
 * own ramp and keeps it.
 */
export function autoColorBy(
  features: Feature[],
  render: CanvasDataRender,
  profiles: PropertyProfile[] = profileProperties(features),
): CanvasColorBy | null {
  if (render === 'heatmap' || features.length < 2) return null
  const measure = pickMeasure(profiles, features.length)
  if (measure) return valueColorBy(features, measure.name)
  const category = pickCategory(profiles, features.length)
  if (category) return categoryColorBy(features, category.name)
  return null
}

/**
 * Points with a measure are sized by it, the way a reader expects a bigger
 * city to be a bigger dot, and keep colour free for a category. Lines and
 * shapes have no size to give, so the measure goes to colour.
 */
export function autoDataStyle(
  features: Feature[],
  render: CanvasDataRender,
  base: CanvasDataStyle,
): CanvasDataStyle {
  if (render === 'heatmap' || features.length < 2) return base
  const profiles = profileProperties(features)

  if (render === 'points') {
    const measure = pickMeasure(profiles, features.length)
    const category = pickCategory(profiles, features.length)
    if (!measure && !category) return base
    return {
      ...base,
      ...(measure ? { sizeBy: sizeBy(features, measure.name) } : {}),
      ...(category ? { colorBy: categoryColorBy(features, category.name) } : {}),
    }
  }

  const colorBy = autoColorBy(features, render, profiles)
  if (!colorBy) return base
  // A choropleth reads only once the fill is solid and the outlines recede.
  if (render === 'shapes') return { ...base, opacity: 0.75, size: 1, colorBy }
  return { ...base, colorBy }
}
