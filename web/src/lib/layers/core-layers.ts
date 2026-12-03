import type { BasemapPoiLook } from '@/lib/map/style/basemap-poi-look'
import {
  LayerType,
  MapEngine,
  MapboxLayerType,
} from '@/types/map.types'
import type { Layer } from '@/types/map.types'
import {
  getPlacePolygonFillColor,
  getPlacePolygonStrokeColor,
} from './layer-colors'
import { getCustomColorTint } from '@/lib/color/color-tint'
import {
  markerGlyphSizeForRadius,
  MARKER_PLATE_SIZE,
  MARKER_RING_WIDTH,
} from '@/lib/map-marker/marker-metrics.mjs'
import {
  MARKER_GLYPH_PLACEMENT,
  MARKER_PLATE_PLACEMENT,
} from '@/lib/map-marker/marker-layers'

// Search results layer constants - these are internal and not user-modifiable
export const SEARCH_RESULTS_LAYER_ID = 'search-results-internal'
export const SEARCH_RESULTS_SOURCE_ID = 'search-results-source-internal'
export const SEARCH_RESULTS_LABELS_LAYER_ID = 'search-results-labels-internal'

// Saved places (bookmarks) layer constants - internal, driven by the virtual
// "Saved places" group in the layer selector rather than toggled directly.
export const BOOKMARKS_SOURCE_ID = 'bookmarks-source-internal'
export const BOOKMARKS_CIRCLES_LAYER_ID = 'bookmarks-circles-internal'
export const BOOKMARKS_ICONS_LAYER_ID = 'bookmarks-icons-internal'

// The open collection's places, drawn as full POI markers over the saved-place dots.
export const COLLECTION_MARKERS_SOURCE_ID = 'collection-markers-source-internal'
export const COLLECTION_MARKERS_LAYER_ID = 'collection-markers-internal'
export const COLLECTION_LABELS_LAYER_ID = 'collection-labels-internal'

export const RECENT_PLACES_SOURCE_ID = 'recent-places-source-internal'
export const RECENT_PLACES_LAYER_ID = 'recent-places-internal'

// Place polygon layer constants - these are internal and not user-modifiable
export const PLACE_POLYGON_LAYER_ID = 'place-polygon-internal'
export const PLACE_POLYGON_SOURCE_ID = 'place-polygon-source-internal'
export const PLACE_POLYGON_FILL_LAYER_ID = 'place-polygon-fill-internal'
export const PLACE_POLYGON_STROKE_LAYER_ID = 'place-polygon-stroke-internal'

/** Lettering for a POI's name under its marker, shared by every marker set. */
const POI_LABEL_LAYOUT = {
  'symbol-z-elevate': true,
  'text-size': 13,
  'text-field': ['get', 'name'],
  // Matches Mapbox Standard's native POI label font stack — and, through
  // the MapLibre font table, the SemiBold the basemap's own POI labels
  // are set in. A search result and the basemap POI under it are the same
  // place, so they have to be lettered the same way.
  'text-font': ['DIN Pro Medium', 'Arial Unicode MS Regular'],
  // A long name wraps into a block under its marker rather than reaching
  // across the street either side of it; the basemap uses the same width.
  'text-max-width': 7,
  'text-line-height': 1.05,
  'text-padding': ['interpolate', ['linear'], ['zoom'], 16, 6, 17, 4],
  'text-offset': [0, 1],
  'text-anchor': 'top',
  'text-allow-overlap': false,
  'text-ignore-placement': false,
  // Per-result rank (0 = nearest/best). Lower sort keys are placed first, so
  // the top results win collisions and their labels stay visible.
  'symbol-sort-key': ['get', 'sortKey'],
}

// Search results layer configuration - this layer is always present but hidden when no results
export const SEARCH_RESULTS_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  name: 'Search Results (Internal)',
  type: LayerType.CUSTOM,
  engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
  showInLayerSelector: false, // Hidden from user - not user-modifiable
  visible: false, // Hidden by default
  icon: null,
  order: 9999, // Very high order to ensure it's on top
  groupId: null,
  configuration: {
    id: SEARCH_RESULTS_LABELS_LAYER_ID,
    type: MapboxLayerType.SYMBOL,
    source: SEARCH_RESULTS_SOURCE_ID,
    // No minzoom: labels show at every zoom. The engine's built-in collision
    // (text-allow-overlap: false, below) hides any label that would overlap
    // another, so clutter is prevented without a hard zoom cutoff.
    filter: ['has', 'name'],
    layout: POI_LABEL_LAYOUT,
  },
}

/**
 * The halo behind a POI label, per flavor. Mirrors the `poi_halo` token the
 * basemap resolves for its own labels — a search result and the basemap POI
 * under it are the same place, so they get the same treatment.
 */
const POI_LABEL_HALO = { light: '#FFFFFF', dark: '#0D0D0D' }

/**
 * Wide and slightly soft, so the halo reads as space around the letters rather
 * than as an outline traced behind them. Same pair as `POI_PAINT` in
 * `convert-basemap-style.mjs`.
 */
function poiLabelHalo(isDark: boolean): Record<string, unknown> {
  return {
    'text-halo-width': 1.5,
    'text-halo-blur': 0.4,
    'text-halo-color': isDark ? POI_LABEL_HALO.dark : POI_LABEL_HALO.light,
  }
}

/**
 * What a search-result label is painted with.
 *
 * Built per call rather than baked into the config above, because it depends
 * on two things the config cannot see: the app theme, and the live category
 * palette the server serves. It used to be a hand-written `measure-light` ramp
 * per category — a second copy of the palette, at lightnesses that were never
 * the basemap's — and on MapLibre it never reached its night half at all:
 * `stripMapboxExpressions` collapses a `measure-light` interpolation to its
 * brightest stop, so the night map drew daylight-orange labels with a white
 * halo over dark ground.
 *
 * The ink is the same tint the basemap's POI labels wear (`@poi_ink_*`, which
 * is `getCustomColorTint(...).foreground`), out of the same function, so the
 * two cannot drift again.
 */
export function searchResultLabelPaint(options: {
  isDark: boolean
  categories: string[]
  categoryColor: (category: string) => string
}): Record<string, unknown> {
  const { isDark, categories, categoryColor } = options
  const ink = (category: string) => {
    const color = categoryColor(category)
    return getCustomColorTint(color, 'solid', isDark)?.foreground ?? color
  }

  // `default` is the fallback arm rather than a case of its own, which is also
  // what happens to a result whose category the palette does not name. A
  // `match` needs at least one real arm, so a palette carrying nothing else
  // has to come out as the bare colour instead.
  const named = categories.filter(c => c !== 'default')

  return {
    ...poiLabelHalo(isDark),
    'text-color': named.length
      ? ['match', ['get', 'category'], ...named.flatMap(c => [c, ink(c)]), ink('default')]
      : ink('default'),
  }
}

// Default empty GeoJSON for the search results source
export const EMPTY_SEARCH_RESULTS_GEOJSON = {
  type: 'FeatureCollection' as const,
  features: [],
}

// ---------------------------------------------------------------------------
// Saved places (bookmarks)
//
// Two native layers over one GeoJSON source, so the number of saved places
// on screen is a GPU concern rather than a DOM one:
//
//   circles  — every place, at every zoom. The low-zoom overview.
//   icons    — the collection's glyph, once the dot is big enough to hold one.
//
// There is deliberately no label layer: a dot's colour and glyph say which
// collection it belongs to, and naming every saved place buries the basemap.
//
// Written in the Mapbox dialect (`measure-light`, `symbol-z-elevate`); the
// MapLibre conversion in `map.utils.ts` strips what that engine can't read, so
// these must be added through `mapStrategy.addLayer` rather than the raw map.
// ---------------------------------------------------------------------------

/**
 * The dot, its ring and its glyph are one object drawn as two layers, so all
 * three sizes key off the same zoom breakpoints. They were drifting apart
 * every time one was tuned in isolation — a ring too heavy for its dot, a
 * glyph that kept its size while the circle under it shrank — so they are
 * derived here instead of hand-written three times.
 *
 *   full      — 9.5px radius + 1.5px ring = ~22px, the size of a native
 *               Mapbox POI marker. Held flat above this, since the basemap's
 *               own POI sprites don't scale with zoom either.
 *   marker    — still marker-shaped, glyph fully opaque.
 *   collapsed — a plain dot. The glyph has finished fading and shrinking by
 *               exactly this zoom, so the circle never sits around as an
 *               empty disc.
 *   min       — a pinprick. The low-zoom view answers "where have I saved
 *               things", which reads as dots, not markers.
 *   hidden    — gone entirely. Zoomed out past a metro area, a scatter of
 *               pinpricks is noise rather than information, so saved places
 *               fade out instead of speckling a continent.
 */
const DOT = {
  zoom: { hidden: 10, min: 10.5, collapsed: 13.5, marker: 14, full: 15 },
  // Only the ramp is local. Where it ends is the shared marker size, so a
  // saved place at full zoom is exactly the mark a search result and a canvas
  // pin are — see `map-marker/marker-metrics`.
  radius: { min: 1, collapsed: 2.5, marker: 6, full: MARKER_PLATE_SIZE / 2 },
} as const

/** Glyphs appear once the dot is big enough to hold one legibly. */
export const BOOKMARKS_ICON_MINZOOM = DOT.zoom.collapsed

/**
 * A marker held at full size at every zoom.
 *
 * Saved places shrink and fade on the way out because the low-zoom question
 * is "where have I saved things", which reads as dots. A mark someone placed
 * deliberately — a search result, a pin on a canvas — is answering a
 * different question and has to stay the size it was put down at, the way the
 * basemap's own POI sprites do.
 */
export const MARKER_CIRCLE_RADIUS = DOT.radius.full
export const MARKER_CIRCLE_STROKE_WIDTH = MARKER_RING_WIDTH
export const MARKER_ICON_SIZE = markerGlyphSizeForRadius(DOT.radius.full)

/**
 * NB: a `['zoom']` interpolate has to be the OUTERMOST expression of a paint
 * property. Wrapping this in arithmetic (as an earlier revision did, to add a
 * hover bump) makes both engines reject the layer outright, which shows up as
 * a glyph floating with no circle under it rather than as an obvious error.
 */
const BOOKMARK_CIRCLE_RADIUS = [
  'interpolate',
  ['linear'],
  ['zoom'],
  DOT.zoom.min,
  DOT.radius.min,
  DOT.zoom.collapsed,
  DOT.radius.collapsed,
  DOT.zoom.marker,
  DOT.radius.marker,
  DOT.zoom.full,
  DOT.radius.full,
]

/**
 * Fades out below `hidden` rather than cutting off at the layer's minzoom, so
 * saved places dissolve as you zoom out instead of vanishing between frames.
 * The ring carries its own opacity — `circle-opacity` only covers the fill, so
 * without this the outline would hang around after the dot had gone.
 */
const BOOKMARK_CIRCLE_OPACITY = [
  'interpolate',
  ['linear'],
  ['zoom'],
  DOT.zoom.hidden,
  0,
  DOT.zoom.min,
  1,
]

/** Hairline while it's a dot, full ring once it's a marker. */
const BOOKMARK_CIRCLE_STROKE_WIDTH = [
  'interpolate',
  ['linear'],
  ['zoom'],
  DOT.zoom.collapsed,
  0.5,
  DOT.zoom.full,
  1.5,
]

/** Tracks the circle exactly, so the glyph shrinks as its dot does. */
const BOOKMARK_ICON_SIZE = [
  'interpolate',
  ['linear'],
  ['zoom'],
  DOT.zoom.collapsed,
  markerGlyphSizeForRadius(DOT.radius.collapsed),
  DOT.zoom.marker,
  markerGlyphSizeForRadius(DOT.radius.marker),
  DOT.zoom.full,
  markerGlyphSizeForRadius(DOT.radius.full),
]

/**
 * Fades across the same window the circle collapses in, so the glyph is gone
 * at the moment the dot reaches its small size — rather than popping out at a
 * threshold of its own while the circle is still mid-shrink.
 */
const BOOKMARK_ICON_OPACITY = [
  'interpolate',
  ['linear'],
  ['zoom'],
  DOT.zoom.collapsed,
  0,
  DOT.zoom.marker,
  1,
]

/**
 * Halo/stroke color that flips with the map's light preset — dark at night,
 * white by day. Same treatment the search-result labels use.
 */
export const MARKER_CONTRAST_COLOR = [
  'interpolate',
  ['linear'],
  ['measure-light', 'brightness'],
  0.25,
  '#0D0D0D',
  0.3,
  '#FFFFFF',
]

export const BOOKMARKS_CIRCLES_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  name: 'Saved Places Circles (Internal)',
  type: LayerType.CUSTOM,
  engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
  showInLayerSelector: false,
  visible: false,
  icon: null,
  order: 9996,
  groupId: null,
  configuration: {
    id: BOOKMARKS_CIRCLES_LAYER_ID,
    type: MapboxLayerType.CIRCLE,
    source: BOOKMARKS_SOURCE_ID,
    // Fully transparent by this zoom anyway; the cutoff just stops the engine
    // drawing thousands of invisible circles at continent scale.
    minzoom: DOT.zoom.hidden,
    layout: {},
    paint: {
      'circle-color': ['get', 'iconColor'],
      'circle-radius': BOOKMARK_CIRCLE_RADIUS,
      'circle-stroke-width': BOOKMARK_CIRCLE_STROKE_WIDTH,
      'circle-opacity': BOOKMARK_CIRCLE_OPACITY,
      'circle-stroke-opacity': BOOKMARK_CIRCLE_OPACITY,
      'circle-stroke-color': MARKER_CONTRAST_COLOR,
      ...MARKER_PLATE_PLACEMENT,
    },
  },
}

export const BOOKMARKS_ICONS_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  name: 'Saved Places Icons (Internal)',
  type: LayerType.CUSTOM,
  engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
  showInLayerSelector: false,
  visible: false,
  icon: null,
  order: 9997,
  groupId: null,
  configuration: {
    id: BOOKMARKS_ICONS_LAYER_ID,
    type: MapboxLayerType.SYMBOL,
    source: BOOKMARKS_SOURCE_ID,
    minzoom: BOOKMARKS_ICON_MINZOOM,
    layout: {
      ...MARKER_GLYPH_PLACEMENT,
      // Image ids are registered by `map-icon-images.ts` under this scheme.
      'icon-image': ['concat', 'bm-', ['get', 'iconPack'], '-', ['get', 'icon']],
      'icon-size': BOOKMARK_ICON_SIZE,
    },
    paint: {
      'icon-opacity': BOOKMARK_ICON_OPACITY,
    },
  },
}

// Default empty GeoJSON for the saved places source
export const EMPTY_BOOKMARKS_GEOJSON = {
  type: 'FeatureCollection' as const,
  features: [],
}

// Full size at every zoom, unlike the saved-place dots. Baked images, since the
// dots' white-glyph-over-circle pair cannot draw a POI's tinted glyph.

export const COLLECTION_MARKERS_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  name: 'Collection Markers (Internal)',
  type: LayerType.CUSTOM,
  engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
  showInLayerSelector: false,
  visible: false,
  icon: null,
  order: 9998,
  groupId: null,
  configuration: {
    id: COLLECTION_MARKERS_LAYER_ID,
    type: MapboxLayerType.SYMBOL,
    source: COLLECTION_MARKERS_SOURCE_ID,
    layout: {
      ...MARKER_GLYPH_PLACEMENT,
      'icon-image': ['get', 'markerImage'],
      'icon-size': 1,
      'symbol-sort-key': ['get', 'sortKey'],
    },
  },
}

export const COLLECTION_LABELS_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  ...COLLECTION_MARKERS_LAYER_CONFIG,
  name: 'Collection Labels (Internal)',
  order: 9999,
  configuration: {
    id: COLLECTION_LABELS_LAYER_ID,
    type: MapboxLayerType.SYMBOL,
    source: COLLECTION_MARKERS_SOURCE_ID,
    filter: ['has', 'name'],
    layout: POI_LABEL_LAYOUT,
  },
}

/** A label layer's layout: the basemap POIs' own lettering when the style has any. */
export function poiLabelLayout(look: BasemapPoiLook | null): Record<string, unknown> {
  return look
    ? { ...look.layout, 'text-field': ['get', 'name'], 'symbol-sort-key': ['get', 'sortKey'] }
    : POI_LABEL_LAYOUT
}

/** Labels are set in their marker's glyph colour, as search results are. */
export function collectionLabelPaint(isDark: boolean): Record<string, unknown> {
  return { ...poiLabelHalo(isDark), 'text-color': ['get', 'ink'] }
}

// Recently viewed places, drawn as basemap POIs are and slotted just under
// them, so a real POI wins placement. The look is copied from the style's own
// POI layer; this lettering is the fallback for a style with none to copy.
const RECENT_PLACES_ZOOM = { hidden: 12, shown: 13 }

export const RECENT_PLACES_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  name: 'Recent Places (Internal)',
  type: LayerType.CUSTOM,
  engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
  showInLayerSelector: false,
  visible: false,
  icon: null,
  order: 9995,
  groupId: null,
  configuration: {
    id: RECENT_PLACES_LAYER_ID,
    type: MapboxLayerType.SYMBOL,
    source: RECENT_PLACES_SOURCE_ID,
    slot: 'poi',
    minzoom: RECENT_PLACES_ZOOM.hidden,
    layout: {
      ...POI_LABEL_LAYOUT,
      'icon-image': ['get', 'markerImage'],
      'text-optional': true,
    },
  },
}

/** Per-feature layout, laid over whichever look the layer borrows. */
export const RECENT_PLACES_OWN_LAYOUT = {
  'icon-image': ['get', 'markerImage'],
  'text-field': ['get', 'name'],
  'symbol-sort-key': ['get', 'sortKey'],
}

/** Lettered in the marker's glyph colour, fading in with it. */
export function recentPlacesPaint(isDark: boolean): Record<string, unknown> {
  const fade = [
    'interpolate',
    ['linear'],
    ['zoom'],
    RECENT_PLACES_ZOOM.hidden,
    0,
    RECENT_PLACES_ZOOM.shown,
    1,
  ]
  return {
    ...collectionLabelPaint(isDark),
    'icon-opacity': fade,
    'text-opacity': fade,
  }
}

// Place geometry layer configurations - used for showing place boundaries and lines
export const PLACE_POLYGON_FILL_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  name: 'Place Polygon Fill (Internal)',
  type: LayerType.CUSTOM,
  engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
  showInLayerSelector: false, // Hidden from user - not user-modifiable
  visible: false, // Hidden by default
  icon: null,
  order: 9998, // High order to ensure it's visible but below search results
  groupId: null,
  configuration: {
    id: PLACE_POLYGON_FILL_LAYER_ID,
    type: MapboxLayerType.FILL,
    source: PLACE_POLYGON_SOURCE_ID,
    slot: 'middle',
    filter: ['in', ['geometry-type'], ['literal', ['Polygon', 'MultiPolygon']]], // Only render polygons
    layout: {},
    paint: {
      'fill-color': getPlacePolygonFillColor(), // Will be updated reactively by updatePlacePolygonColors
      'fill-opacity': 0.08,
      'fill-emissive-strength': 1,
    },
  },
}

export const PLACE_POLYGON_STROKE_LAYER_CONFIG: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
> = {
  name: 'Place Geometry Stroke (Internal)',
  type: LayerType.CUSTOM,
  engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
  showInLayerSelector: false, // Hidden from user - not user-modifiable
  visible: false, // Hidden by default
  icon: null,
  order: 9999, // Highest order to ensure stroke is on top
  groupId: null,
  configuration: {
    id: PLACE_POLYGON_STROKE_LAYER_ID,
    type: MapboxLayerType.LINE,
    source: PLACE_POLYGON_SOURCE_ID,
    slot: 'top',
    // No filter - renders all geometry types (Polygon, MultiPolygon, LineString)
    layout: {
      'line-join': 'round',
      'line-cap': 'round',
    },
    paint: {
      'line-color': getPlacePolygonStrokeColor(), // Will be updated reactively by updatePlacePolygonColors
      'line-width': [
        'interpolate',
        ['linear'],
        ['zoom'],
        10,
        0.2,
        18,
        3,
        21,
        6,
      ],
      'line-opacity': 0.75,
      'line-emissive-strength': 1,
    },
  },
}

// Empty GeoJSON for when no place polygon exists
export const EMPTY_PLACE_POLYGON_GEOJSON = {
  type: 'FeatureCollection' as const,
  features: [],
}

// Core layer IDs - these layers are managed entirely by the application
export const CORE_LAYER_IDS = {
  SEARCH_RESULTS: 'core:search-results',
  SEARCH_RESULTS_LABELS: 'core:search-results-labels',
  PLACE_GEOMETRY_FILL: 'core:place-geometry-fill',
  PLACE_GEOMETRY_STROKE: 'core:place-geometry-stroke',
} as const

// Core layers that are essential for app functionality
export const CORE_LAYERS: Omit<
  Layer,
  'id' | 'userId' | 'createdAt' | 'updatedAt'
>[] = [
  // Search results layer (for showing search results on map)
  {
    ...SEARCH_RESULTS_LAYER_CONFIG,
    name: 'Search Results (Core)',
    showInLayerSelector: false, // Hidden from UI
    order: 99998,
  },

  // Place geometry fill layer (for highlighting selected places)
  {
    ...PLACE_POLYGON_FILL_LAYER_CONFIG,
    name: 'Place Geometry Fill (Core)',
    showInLayerSelector: false, // Hidden from UI
    order: 99997,
  },

  // Place geometry stroke layer (for highlighting selected places)
  {
    ...PLACE_POLYGON_STROKE_LAYER_CONFIG,
    name: 'Place Geometry Stroke (Core)',
    showInLayerSelector: false, // Hidden from UI
    order: 99999,
  },
]
