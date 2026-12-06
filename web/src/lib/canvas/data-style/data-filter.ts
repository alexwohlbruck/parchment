/**
 * A category filter edited as a checklist. Whichever list is shorter is
 * stored, so hiding one value of fifty stays a one-item exclusion.
 */
import type { CanvasDataFilter } from '@/types/canvas.types'

export function shownValues(
  filter: CanvasDataFilter | null | undefined,
  values: string[],
): Set<string> {
  if (filter?.kind !== 'category') return new Set(values)
  const listed = new Set(filter.values)
  return new Set(
    values.filter(v => (filter.mode === 'include' ? listed.has(v) : !listed.has(v))),
  )
}

export function categoryFilter(
  property: string,
  shown: Set<string>,
  values: string[],
): CanvasDataFilter {
  const hidden = values.filter(v => !shown.has(v))
  if (shown.size < hidden.length) {
    return { kind: 'category', property, mode: 'include', values: [...shown] }
  }
  return { kind: 'category', property, mode: 'exclude', values: hidden }
}
