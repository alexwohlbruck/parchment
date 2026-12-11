import type { DataDrivenPropertyValueSpecification } from 'maplibre-gl'
import { buildingColor, unpaintedBuildingColor } from '@/lib/map-style/building-color.mjs'
import { buildingFacadeSeed } from '@/lib/map-style/building-facade'
import { FACADE_UNKNOWN } from '@/lib/map/lighting/facade-shader'
import { type FlavorId } from '@/lib/map-style/tokens'
import { specLayers } from '@/lib/map-style/layer-groups'
import { replaceablePaint } from '@/lib/map-objects/landmarks/landmarks'

/**
 * The building layer's height and base as the spec defines them, zoom ramp and
 * all — so anything that switches 3D buildings back on restores exactly what
 * the style had rather than a hand-rolled copy that can drift from it.
 */
const buildingLayer = specLayers.find(l => l.type === 'fill-extrusion')

export const BUILDING_HEIGHT_EXPRESSION = buildingLayer?.paint?.['fill-extrusion-height']

export const BUILDING_BASE_EXPRESSION = buildingLayer?.paint?.['fill-extrusion-base']

/**
 * The building layer's height and base with 3D buildings on or off. Off is still
 * a zoom curve: a feature state written before the tiles are laid out again is
 * read through the old one's shape.
 */
export function buildings3dPaint(on: boolean): Record<'fill-extrusion-height' | 'fill-extrusion-base', DataDrivenPropertyValueSpecification<number>> {
  return {
    'fill-extrusion-height': replaceablePaint(
      'fill-extrusion',
      'fill-extrusion-height',
      on ? BUILDING_HEIGHT_EXPRESSION : ['interpolate', ['linear'], ['zoom'], 14, 0, 14.4, 0],
    ),
    'fill-extrusion-base': on ? BUILDING_BASE_EXPRESSION : 0,
  }
}

/** The footprint outline that stands in for the roofline looking straight down. */
export const BUILDING_ROOF_EDGE_LAYER = 'Building roof edge'

/** OpenMapTiles property names for building extrusion height. */
export const BUILDING_HEIGHT_PROPERTY = 'render_height'

export const BUILDING_MIN_HEIGHT_PROPERTY = 'render_min_height'

/** The plan-view outline, rounded exactly as far as the extrusion it traces. */
export function withRoundedRoofEdge(layers: any[]): any[] {
  const radius = layers.find(l => l.type === 'fill-extrusion')?.layout?.['fill-extrusion-rounded-corner-distance']
  if (!radius) return layers
  return layers.map(l => l.id !== BUILDING_ROOF_EDGE_LAYER ? l : {
    ...l,
    layout: { ...l.layout, 'line-rounded-corner-distance': radius },
  })
}

export interface BuildingPaint {
  tint: number
  pastels?: string[]
}

/** A building's colour from its tagged paint, or its cast when it has none or the theme draws buildings plain. */
export function paintedBuildingColor(flavor: FlavorId, { tint, pastels }: BuildingPaint, properties: string[]): unknown {
  const unpainted = unpaintedBuildingColor(flavor, undefined, pastels)
  return tint ? buildingColor(tint, '@building_3d_fill_extrusion_color', properties, unpainted) : unpainted
}

/** The extruded buildings' colour, with the flavor's casts for unpainted ones. */
export function withBuildingColor(layers: any[], flavor: FlavorId, paint: BuildingPaint): any[] {
  return layers.map(l => l.type !== 'fill-extrusion' ? l : {
    ...l,
    paint: {
      ...l.paint,
      'fill-extrusion-color': paintedBuildingColor(flavor, paint, ['colour']),
      // Lit, and casting, once the map's shading is on; see `building-shade.ts`.
      'fill-extrusion-cast-shadows': true,
      'fill-extrusion-facade-style': FACADE_UNKNOWN,
      'fill-extrusion-facade-seed': buildingFacadeSeed(),
    },
  })
}
