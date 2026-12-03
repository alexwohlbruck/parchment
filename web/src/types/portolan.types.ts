/**
 * Portolan transit tile types.
 *
 * Portolan is the pipeline that charts GTFS feeds into schematic transit
 * ribbons and cuts them into MVT pyramids. Barrelman serves those pyramids
 * at /tiles/portolan/*, which parchment reaches through the server proxy
 * (/proxy/portolan/*). Schemas mirror the portolan atlas so a server change
 * breaks typecheck rather than a screen:
 *   portolan/web/src/lib/api.ts (TilesIndexEntry, TileJSON, StyleSet)
 *   portolan/internal/atlas/atlas.go (index.json writer)
 *   portolan/internal/pipeline/pipeline.go ~889 (ribbon props)
 *   portolan/internal/pipeline/stations.go ~1114 (symbol props)
 */

import type { TransitRouteType } from '@server/types/trip.types'

/** One row of /tiles/portolan/index.json — every feed with a cut pyramid.
 *  Bounds and maxzoom ride along so every vector source can be built from
 *  the index alone, without touching each feed's tiles.json. */
export interface PortolanIndexEntry {
  feed: string
  name?: string
  bounds?: number[] // [w,s,e,n]
  maxzoom: number
}

/** A merged tier's tiles.json — one pyramid holding every feed in `feeds`,
 *  each feature tagged with its owning feed as `_feed`. */
export interface PortolanMergedTileJSON {
  feeds: string[]
  minzoom?: number
  maxzoom: number
  bounds?: number[]
  version?: string
}

/** Per-class render style from the feed's resolved style manifest
 *  (<out>.style.json, served next to the pyramid). Colors ride inline in
 *  the tiles; the manifest carries width/opacity multipliers per class. */
export interface PortolanModeStyle {
  color?: string
  width: number
  opacity: number
  band_floor?: number
  trunk?: string
  hidden?: boolean
}

export interface PortolanStyleSet {
  modes: Record<string, PortolanModeStyle>
  colors?: Record<string, string>
  names?: Record<string, string>
  caterpillars?: boolean
  osm_stop_names?: boolean
}

/** Portolan's mode classes, in display order. The follow-up UI groups
 *  these as rail/bus/ferry/other; the renderer filters per class. */
export const PORTOLAN_CLASSES = [
  'metro',
  'tram',
  'regional',
  'monorail',
  'funicular',
  'cable',
  'aerial',
  'ferry',
  'bus',
] as const
export type PortolanClass = (typeof PORTOLAN_CLASSES)[number]

/** The trip planner names a route's type rather than numbering it. */
const PLANNER_CLASSES: Record<TransitRouteType, PortolanClass> = {
  tram: 'tram',
  subway: 'metro',
  rail: 'regional',
  bus: 'bus',
  trolleybus: 'bus',
  ferry: 'ferry',
  cable_tram: 'cable',
  aerial_lift: 'aerial',
  funicular: 'funicular',
  monorail: 'monorail',
}

/**
 * The class portolan files a GTFS `route_type` under — the port of
 * `mode.Of` (internal/mode/mode.go), basic types then the extended HVT
 * ranges. Portolan keys everything off the class and never the raw
 * number, so anything matching parchment's routes against portolan's has
 * to ask the same question the same way.
 *
 * Returns null for a type portolan calls unknown, which matches nothing
 * rather than matching the first thing tried.
 */
export function portolanClassOf(routeType?: number | TransitRouteType | null): PortolanClass | null {
  if (routeType == null) return null
  if (typeof routeType === 'string') return PLANNER_CLASSES[routeType] ?? null

  switch (routeType) {
    case 0: return 'tram'
    case 1: return 'metro'
    case 2: return 'regional'
    case 3: case 11: return 'bus' // bus, trolleybus
    case 4: return 'ferry'
    case 5: return 'cable'
    case 6: return 'aerial'
    case 7: return 'funicular'
    case 12: return 'monorail'
  }

  if (routeType >= 100 && routeType < 300) return 'regional' // rail + coach
  if (routeType === 405) return 'monorail'
  if (routeType >= 400 && routeType < 500) return 'metro'
  if (routeType >= 700 && routeType < 900) return 'bus'
  if (routeType >= 900 && routeType < 1000) return 'tram'
  if (routeType >= 1000 && routeType < 1300) return 'ferry' // water, air, taxi
  if (routeType >= 1300 && routeType < 1400) return 'aerial'
  if (routeType >= 1400 && routeType < 1500) return 'funicular'
  if (routeType >= 1700 && routeType < 1800) return 'cable'

  return null
}
