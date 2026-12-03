// ── ids ────────────────────────────────────────────────────────────────
export const SRC_STATIONS = 'portolan-stations'

export const SRC_ISOLATED_LINE = 'portolan-isolated-line'

export const ISOLATED_LINE = 'portolan-isolated-line'

export const ISOLATED_LINE_GHOST = 'portolan-isolated-line-ghost'

export const SRC_DRAWN_LINES = 'portolan-drawn-lines'

export const DRAWN_LINES = 'portolan-drawn-lines'

export const DRAWN_LINES_GHOST = 'portolan-drawn-lines-ghost'

export const TILE_SOURCE_PREFIX = 'portolan-tiles-'

export const srcTiles = (feed: string) => `${TILE_SOURCE_PREFIX}${feed}`

export const feedOfSource = (sid: string) => sid.slice(TILE_SOURCE_PREFIX.length)

export const steadyId = (feed: string) => `portolan-ribbon-steady-${feed}`

export const rampId = (kind: string, feed: string) => `portolan-ribbon-${kind}-${feed}`

export const ferryId = (feed: string) => `portolan-ribbon-ferry-${feed}`

/** The basemap's ferry lane layer, MapLibre spec then Mapbox Standard. */
export const BASEMAP_FERRY_LAYERS = ['Ferry line', 'ferry']

// Layers whose features can open a stop detail (they carry gtfs_ids on
// current tiles; older tiles lack it and simply offer no affordance).
export const STOP_CLICK_LAYERS = [
  'portolan-station-markers',
  'portolan-station-labels',
  'portolan-station-labels-hi',
]

// Layers whose features ARE a route: the caterpillar bullets riding the
// ribbons and the word labels set along them. Each names exactly one
// route, which is what makes it a link where a station's bullet strip —
// one composed image for the whole row — cannot be.
export const ROUTE_CLICK_LAYERS = ['portolan-cats', 'portolan-cat-text']

export const ghostId = (id: string) => `${id}-ghost`
