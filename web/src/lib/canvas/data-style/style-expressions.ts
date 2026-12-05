/**
 * A data layer's style choices as MapLibre expressions.
 */
import type {
  CanvasColorBy,
  CanvasDataFilter,
  CanvasSizeBy,
} from '@/types/canvas.types'

type Expression = unknown[]

/** A property is present only if it holds something other than "". */
function hasValue(property: string): Expression {
  return ['all', ['has', property], ['!=', ['to-string', ['get', property]], '']]
}

function asNumber(property: string): Expression {
  return ['to-number', ['get', property], 0]
}

function asString(property: string): Expression {
  return ['to-string', ['get', property]]
}

export function colorExpression(
  colorBy: CanvasColorBy,
  resolve: (color: string) => string = c => c,
): unknown {
  if (colorBy.kind === 'category') {
    const other = resolve(colorBy.otherColor)
    if (!colorBy.categories.length) return other
    return [
      'match',
      asString(colorBy.property),
      ...colorBy.categories.flatMap(c => [c.value, resolve(c.color)]),
      other,
    ]
  }

  const { breaks, colors, property } = colorBy
  if (!colors.length) return '#a1a1aa'
  if (colors.length === 1) return resolve(colors[0])
  const step: Expression = ['step', asNumber(property), resolve(colors[0])]
  for (let i = 1; i < colors.length; i++) step.push(breaks[i], resolve(colors[i]))
  return ['case', hasValue(property), step, '#a1a1aa']
}

/** Radius scaled by area, so a value twice as big reads twice as big. */
export function radiusExpression(sizeBy: CanvasSizeBy): unknown {
  const [low, high] = sizeBy.domain.map(v => Math.sqrt(Math.max(0, v)))
  const [minRadius, maxRadius] = sizeBy.range
  if (!(high > low)) return minRadius
  return [
    'case',
    hasValue(sizeBy.property),
    [
      'interpolate',
      ['linear'],
      ['sqrt', ['max', 0, asNumber(sizeBy.property)]],
      low,
      minRadius,
      high,
      maxRadius,
    ],
    minRadius,
  ]
}

/** Null when the filter, as filled in so far, would not exclude anything. */
export function filterExpression(
  filter: CanvasDataFilter | null | undefined,
): Expression | null {
  if (!filter?.property) return null
  if (filter.kind === 'range') {
    const bounds: Expression[] = []
    if (filter.min != null) bounds.push(['>=', asNumber(filter.property), filter.min])
    if (filter.max != null) bounds.push(['<=', asNumber(filter.property), filter.max])
    if (!bounds.length) return null
    return ['all', hasValue(filter.property), ...bounds]
  }
  if (!filter.values.length) return null
  const member: Expression = ['in', asString(filter.property), ['literal', filter.values]]
  return filter.mode === 'include' ? member : ['!', member]
}

/** Geometry filter and user filter together, if there is one. */
export function combineFilters(
  geometry: Expression,
  filter: Expression | null,
): Expression {
  return filter ? ['all', geometry, filter] : geometry
}
