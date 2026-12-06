/**
 * A data layer's features as a table: one row each, one column per property
 * worth reading, filtered by a search across every value.
 */

import * as turf from '@turf/turf'
import type { Feature } from 'geojson'
import {
  formatPropertyValue,
  isHiddenProperty,
  propertyLabel,
  type InspectedValue,
} from '@/lib/canvas/feature-inspection'

export interface AttributeColumn {
  key: string
  label: string
}

export interface AttributeRow {
  /** Index into the layer's features, which have no ids of their own. */
  index: number
  cells: (InspectedValue | null)[]
}

/** Columns in the order they first appear, bookkeeping left out. */
export function attributeColumns(features: Feature[]): AttributeColumn[] {
  const keys = new Set<string>()
  for (const feature of features) {
    for (const key of Object.keys(feature.properties ?? {})) {
      if (!isHiddenProperty(key)) keys.add(key)
    }
  }
  return [...keys].map(key => ({ key, label: propertyLabel(key) }))
}

/** The rows whose values contain the query, case-insensitively. */
export function attributeRows(
  features: Feature[],
  columns: AttributeColumn[],
  query = '',
  locale?: string,
): AttributeRow[] {
  const needle = query.trim().toLowerCase()
  const rows: AttributeRow[] = []
  features.forEach((feature, index) => {
    const cells = columns.map(column =>
      formatPropertyValue(column.key, feature.properties?.[column.key], locale),
    )
    if (
      needle &&
      !cells.some(cell => cell?.text.toLowerCase().includes(needle))
    ) {
      return
    }
    rows.push({ index, cells })
  })
  return rows
}

/** Where a feature sits, for flying to it and hanging its popup. */
export function featureAnchor(
  feature: Feature,
): { center: [number, number]; bounds: [number, number, number, number] } | null {
  if (!feature.geometry) return null
  const [minLng, minLat, maxLng, maxLat] = turf.bbox(feature)
  if (![minLng, minLat, maxLng, maxLat].every(Number.isFinite)) return null
  const center =
    feature.geometry.type === 'Point'
      ? (feature.geometry.coordinates as [number, number])
      : (turf.pointOnFeature(feature).geometry.coordinates as [number, number])
  return { center, bounds: [minLng, minLat, maxLng, maxLat] }
}
