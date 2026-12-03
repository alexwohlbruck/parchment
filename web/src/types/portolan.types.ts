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
