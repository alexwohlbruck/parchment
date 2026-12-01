import type { StyleSpecification } from 'maplibre-gl'

type Properties = Record<string, unknown> | undefined
type Styled = { id: string; paint?: Properties; layout?: Properties }

export interface PropertyChange {
  layer: string
  kind: 'paint' | 'layout'
  name: string
  value: unknown
}

export interface StyleChanges {
  properties: PropertyChange[]
  /** Present only when the sky differs. */
  sky?: { value: StyleSpecification['sky'] }
}

const same = (a: unknown, b: unknown) => a === b || JSON.stringify(a) === JSON.stringify(b)

/** Paint and layout values that differ between two versions of one layer, leaving visibility to whoever toggles it. */
export function layerChanges(from: Styled, to: Styled): PropertyChange[] {
  const changes: PropertyChange[] = []
  for (const kind of ['paint', 'layout'] as const) {
    const a = from[kind] ?? {}
    const b = to[kind] ?? {}
    for (const name of new Set([...Object.keys(a), ...Object.keys(b)])) {
      if (name === 'visibility' || same(a[name], b[name])) continue
      changes.push({ layer: to.id, kind, name, value: b[name] })
    }
  }
  return changes
}

/**
 * The property writes that turn a live `from` into `to` without replacing it,
 * or null when the two differ in anything a write cannot reach: sources,
 * sprite, layer order, filters, zoom ranges or visibility.
 */
export function styleChanges(from: StyleSpecification, to: StyleSpecification): StyleChanges | null {
  const { layers: fromLayers, sky: fromSky, name: _fromName, ...fromRest } = from
  const { layers: toLayers, sky: toSky, name: _toName, ...toRest } = to
  if (fromLayers.length !== toLayers.length || !same(fromRest, toRest)) return null

  const properties: PropertyChange[] = []
  for (let i = 0; i < toLayers.length; i++) {
    const a = fromLayers[i] as Styled
    const b = toLayers[i] as Styled
    const { paint: _ap, layout: aLayout, ...aRest } = a
    const { paint: _bp, layout: bLayout, ...bRest } = b
    if (!same(aRest, bRest) || !same(aLayout?.visibility, bLayout?.visibility)) return null
    properties.push(...layerChanges(a, b))
  }
  return same(fromSky, toSky) ? { properties } : { properties, sky: { value: toSky } }
}
