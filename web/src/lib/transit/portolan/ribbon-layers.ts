// Layer specs for the route ribbons, as style JSON either engine takes.

import { densifyLine } from '@/lib/geo/geo-densify'
import {
  IS_FERRY,
  NOT_FERRY,
  RIBBON_COLOR,
  ribbonColorWithAlpha,
  STEADY_OFFSET,
  TILE_BAND_FILTER,
  TRANSITION_OFFSET,
  widthExpr,
  type Expr,
} from './expressions'
import { ISOLATION_WIDTH, OCCLUDED_OPACITY } from './isolation'
import { ferryId, ghostId, rampId, srcTiles, steadyId } from './layer-ids'

/** Mapbox Standard lights its layers; ours must glow to keep their colours at night. */
export function emissive(kind: 'line' | 'text' | 'icon', mapbox: boolean): Record<string, number> {
  return mapbox ? { [`${kind}-emissive-strength`]: 1 } : {}
}

export interface RibbonLayer {
  spec: any
  /** The class opacity, before any isolation dim. */
  opacity: Expr
  /** A junction ramp, drawn over the steady ribbons it crosses. */
  ramp: boolean
}

export interface FerryPaint {
  color: Expr
  width: Expr
  dasharray: Expr
  opacity: Expr
}

/**
 * One feed's ribbons in mount order: the steady runs, the junction ramps over them, then
 * ferries, which draw as the basemap's own ferry lanes. `variableOffsets` is the fork's
 * per-vertex line offset; without it a transition rides the midpoint of its two slots.
 */
export function feedRibbonLayers(
  feed: string,
  style: { w: Expr; o: Expr },
  variableOffsets: boolean,
  ferry: FerryPaint,
): RibbonLayer[] {
  const source = srcTiles(feed)
  const ribbon = (id: string, filter: Expr, layout: Record<string, string>, paint: Record<string, Expr>) => ({
    id,
    type: 'line',
    source,
    'source-layer': 'ribbons',
    filter,
    layout,
    paint,
  })
  const round = { 'line-cap': 'round', 'line-join': 'round' }
  const ofKind = (kind: string): Expr => ['all', TILE_BAND_FILTER, NOT_FERRY, ['==', ['get', 'kind'], kind]]

  const layers: RibbonLayer[] = [
    {
      spec: ribbon(steadyId(feed), ofKind('steady'), round, {
        'line-color': RIBBON_COLOR,
        'line-width': widthExpr(style.w),
        'line-offset': STEADY_OFFSET,
      }),
      opacity: style.o,
      ramp: false,
    },
  ]
  for (const kind of ['transition', 'bridge'] as const) {
    layers.push({
      spec: ribbon(rampId(kind, feed), ofKind(kind), round, {
        'line-color': RIBBON_COLOR,
        'line-width': widthExpr(style.w),
        'line-offset':
          kind === 'bridge'
            ? STEADY_OFFSET
            : variableOffsets
              ? TRANSITION_OFFSET
              : ['/', ['+', ['get', 'off_from_px'], ['get', 'off_to_px']], 2],
      }),
      opacity: style.o,
      ramp: true,
    })
  }
  layers.push({
    spec: ribbon(ferryId(feed), ['all', TILE_BAND_FILTER, IS_FERRY], { 'line-join': 'round' }, {
      'line-color': ferry.color,
      'line-width': ferry.width,
      'line-dasharray': ferry.dasharray,
    }),
    opacity: ferry.opacity,
    ramp: false,
  })
  return layers
}

/**
 * How a ribbon goes on the map. MapLibre draws it solid under the buildings with a faint
 * ghost copy over them; Mapbox has one layer with an occlusion opacity, which only works
 * with a constant line-opacity, so the alpha is folded into the colour.
 */
export type RibbonVariant = 'mapbox' | 'solid' | 'ghost'

/** `spec` as the layer to add for `variant`, at `opacity` (already dimmed for isolation). */
export function ribbonVariant(spec: any, opacity: Expr, variant: RibbonVariant): any {
  if (variant === 'mapbox') {
    return {
      ...spec,
      slot: 'middle',
      paint: {
        ...spec.paint,
        'line-color': ribbonColorWithAlpha(spec.paint['line-color'], opacity),
        'line-opacity': 1,
        'line-occlusion-opacity': OCCLUDED_OPACITY,
        ...emissive('line', true),
      },
    }
  }
  if (variant === 'ghost') {
    return { ...spec, id: ghostId(spec.id), paint: { ...spec.paint, 'line-opacity': opacity } }
  }
  return { ...spec, paint: { ...spec.paint, 'line-opacity': opacity } }
}

/** GeoJSON source for lines drawn outside the tiles, densified so sparse segments survive tiling. */
export function routeLineSource(lines: { coordinates: [number, number][]; color: string }[]) {
  return {
    type: 'geojson',
    tolerance: 0,
    buffer: 128,
    data: {
      type: 'FeatureCollection',
      features: lines.map(l => ({
        type: 'Feature' as const,
        properties: { color: l.color },
        geometry: { type: 'LineString' as const, coordinates: densifyLine(l.coordinates) },
      })),
    },
  }
}

/** A line drawn outside the tiles, styled as an isolated ribbon of class width `w` and opacity `o`. */
export function routeLineLayer(id: string, source: string, w: number, o: number, variant: RibbonVariant): any {
  const color: Expr = ['get', 'color']
  const width = widthExpr(w * ISOLATION_WIDTH)
  const layout = { 'line-cap': 'round', 'line-join': 'round' }
  if (variant === 'mapbox') {
    return {
      id,
      type: 'line',
      source,
      slot: 'middle',
      layout,
      paint: {
        'line-color': ribbonColorWithAlpha(color, o),
        'line-width': width,
        'line-opacity': 1,
        'line-occlusion-opacity': OCCLUDED_OPACITY,
        ...emissive('line', true),
      },
    }
  }
  const opacity = variant === 'ghost' ? o * OCCLUDED_OPACITY : o
  return { id, type: 'line', source, layout, paint: { 'line-color': color, 'line-width': width, 'line-opacity': opacity } }
}
