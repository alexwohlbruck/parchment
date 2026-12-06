/**
 * The canvas document: what a canvas's `body` holds, cleartext or decrypted.
 * The server stores it whole and only ever builds a subset (Ask); the clients
 * read and write all of it.
 */

import type { FeatureCollection, Position } from 'geojson'
import type { MapEngine } from './layers.types'

export const MARKER_SHAPES = ['disc', 'square', 'glyph'] as const

/** `disc` is a place, `square` a station, `glyph` the bare icon on a halo. */
export type MarkerShape = (typeof MARKER_SHAPES)[number]

/** A style layer authored in the layer editor. Its source is inlined. */
export interface CanvasStyleLayer {
  id: string
  kind: 'style'
  name: string
  icon?: string | null
  visible: boolean
  configuration: Record<string, unknown>
  engine?: MapEngine[]
}

/**
 * A layer borrowed from the user's library, by id.
 *
 * `name` is this canvas's own word for it — borrowed layers show whatever
 * their source is called until they are renamed here, so a rename never
 * reaches back and renames the layer in your library.
 */
export interface CanvasLibraryLayer {
  id: string
  kind: 'library'
  /** A user layer's id, or a default-template id like `default:hillshade`. */
  layerId: string
  visible: boolean
  name?: string
}

/**
 * A saved place collection drawn as points. Only the collection id lives on
 * the canvas — the places stay under the collection's own encryption, so a
 * server-key canvas never leaks an e2ee collection's contents.
 */
export interface CanvasCollectionLayer {
  id: string
  kind: 'collection'
  collectionId: string
  visible: boolean
  /** This canvas's own word for it; the collection keeps its own name. */
  name?: string
  icon?: string | null
  iconColor?: string | null
}

/**
 * How a data layer draws. One imported file can reasonably be points, a
 * heatmap of the same points, or shapes — so the renderer is a property of
 * the layer rather than baked into the data when it lands.
 */
export type CanvasDataRender = 'points' | 'lines' | 'shapes' | 'heatmap'

export const CANVAS_CLASS_METHODS = ['quantile', 'equal', 'jenks'] as const

/** How a graduated layer splits its values into classes. */
export type CanvasClassMethod = (typeof CANVAS_CLASS_METHODS)[number]

export interface CanvasCategoryColor {
  value: string
  color: string
}

/**
 * Colour driven by a property. Breaks and colours are resolved when the style
 * is chosen, so drawing and the legend never need the data itself.
 */
export type CanvasColorBy =
  | {
      kind: 'category'
      property: string
      palette: string
      categories: CanvasCategoryColor[]
      /** Everything not listed above. */
      otherColor: string
      /** Whether the data has values past the listed ones. */
      hasOther?: boolean
    }
  | {
      kind: 'value'
      property: string
      ramp: string
      method: CanvasClassMethod
      /** Class edges from minimum to maximum: one more than `colors`. */
      breaks: number[]
      colors: string[]
    }

/** Point radius from a numeric property, scaled by area. */
export interface CanvasSizeBy {
  property: string
  /** The data's range, so the scale is fixed when the style is chosen. */
  domain: [number, number]
  /** Radius in pixels at either end of the domain. */
  range: [number, number]
}

export type CanvasDataFilter =
  | {
      kind: 'range'
      property: string
      min?: number | null
      max?: number | null
    }
  | {
      kind: 'category'
      property: string
      mode: 'include' | 'exclude'
      values: string[]
    }

export interface CanvasDataStyle {
  /** A CSS colour. Applied to fills, strokes and dots alike. */
  color?: string
  /** Circle radius / line width / heatmap radius, depending on `render`. */
  size?: number
  opacity?: number
  /** Feature property to label each feature with. */
  labelProperty?: string | null
  /** Absent or null draws every feature in `color`. */
  colorBy?: CanvasColorBy | null
  /** Points only. */
  sizeBy?: CanvasSizeBy | null
  filter?: CanvasDataFilter | null
  /** Group dense points into counted clusters. Points only. */
  cluster?: boolean
  /** Heatmap colour ramp id; the default ramp when absent. */
  heatmapRamp?: string
  minZoom?: number | null
  maxZoom?: number | null
}

/** Where a data layer's features came from, for the row's subtitle. */
export interface CanvasDataOrigin {
  format: 'geojson' | 'kml' | 'gpx' | 'csv' | 'drawn'
  filename?: string
}

/**
 * Geometry the user brought or drew, held inline on the canvas.
 *
 * There is no file store: an imported KML becomes GeoJSON in the canvas
 * document, which is what lets a private canvas hold imported data without
 * the server ever seeing it. It also caps how much you can import — see
 * `MAX_IMPORT_BYTES` in `lib/geo-file/geo-read`.
 */
export interface CanvasDataLayer {
  id: string
  kind: 'data'
  name: string
  visible: boolean
  render: CanvasDataRender
  /**
   * Inline features. Empty when `url` is set — a curated dataset can be tens
   * of megabytes, and a canvas is saved whole.
   */
  data: FeatureCollection
  /** Fetched by the map instead of being inlined. */
  url?: string
  origin?: CanvasDataOrigin
  style?: CanvasDataStyle
}

/** A saved route, drawn as its path. */
export interface CanvasRouteLayer {
  id: string
  kind: 'route'
  routeId: string
  visible: boolean
  color?: string | null
  /** This canvas's own word for it; the route keeps its own name. */
  name?: string
}

/**
 * Friends' live positions on this canvas.
 *
 * Positions are never stored on the canvas — they are read live from the
 * friends store, which decrypts them per device. The layer only records whose
 * positions to draw, and an empty list means everyone sharing with you.
 */
export interface CanvasPeopleLayer {
  id: string
  kind: 'people'
  visible: boolean
  friendHandles?: string[]
  name?: string
}

export type CanvasLayer =
  | CanvasStyleLayer
  | CanvasLibraryLayer
  | CanvasCollectionLayer
  | CanvasDataLayer
  | CanvasRouteLayer
  | CanvasPeopleLayer

export interface CanvasCamera {
  center: [number, number]
  zoom: number
  bearing?: number
  pitch?: number
}

/**
 * The drawing tools. Annotations are not layers: marking up a map is the
 * quickest thing you do on a canvas, and making you create a layer first put
 * a piece of filing between you and a pin. They live in their own bucket and
 * always draw above the layers.
 */
export type AnnotationTool =
  | 'pin'
  | 'line'
  | 'route'
  | 'polygon'
  | 'rectangle'
  | 'circle'
  | 'isochrone'
  | 'doodle'
  /** A free-floating label: the words are the mark. */
  | 'text'
  /** A sticky note pinned to a point, holding several lines. */
  | 'note'

/**
 * Dash patterns a mark's outline can take.
 *
 * Not data-driven in either engine — `line-dasharray` is one of the few paint
 * properties that cannot read a feature — so each style is drawn by its own
 * layer. Keeping the list short keeps that cost to three layers.
 */
export const ANNOTATION_STROKE_STYLES = ['solid', 'dashed', 'dotted'] as const

export type AnnotationStrokeStyle = (typeof ANNOTATION_STROKE_STYLES)[number]

/**
 * How a stroke ends. The names are the engines' own (`line-cap`), and both
 * read it off the feature, so unlike a dash pattern this costs no extra
 * layer.
 */
export const ANNOTATION_STROKE_CAPS = ['round', 'butt', 'square'] as const

export type AnnotationStrokeCap = (typeof ANNOTATION_STROKE_CAPS)[number]

export const ANNOTATION_LABEL_POSITIONS = [
  'top',
  'bottom',
  'left',
  'right',
  'center',
] as const

export type AnnotationLabelPosition =
  (typeof ANNOTATION_LABEL_POSITIONS)[number]

/** What sits behind a text mark so it reads against the map. */
export const ANNOTATION_TEXT_BACKGROUNDS = ['none', 'halo', 'plate'] as const

export type AnnotationTextBackground =
  (typeof ANNOTATION_TEXT_BACKGROUNDS)[number]

export interface CanvasAnnotation {
  id: string
  tool: AnnotationTool
  /**
   * The positions the user clicked, in order. Geometry is derived from these
   * at render time rather than stored — it keeps the document small, and it
   * leaves a rectangle still a rectangle if we ever let one be reshaped.
   */
  positions: Position[]
  /** Circle only: metres from `positions[0]`. */
  radiusMeters?: number
  /**
   * Route only: the path the routing engine snapped through `positions`.
   * Kept alongside the waypoints rather than replacing them, so the route can
   * be re-snapped in another travel mode without losing what was clicked.
   */
  routed?: {
    geometry: Position[]
    mode: 'walking' | 'cycling' | 'driving'
    distance?: number
    duration?: number
  }
  /**
   * Isochrone only: the reachable area the engine returned for the origin in
   * `positions[0]`. Kept alongside the origin rather than replacing it, so
   * the shape can be asked for again in another mode or reach.
   */
  isochrone?: {
    /** Polygon rings — outer first, holes after. */
    geometry: Position[][]
    mode: string
    minutes: number
  }
  /** Text and notes: the words themselves, which also name them in the list. */
  label?: string
  /**
   * Where the label sits relative to the mark. Naming a shape and placing
   * that name on the map are different decisions — a label below a pin
   * covers the thing you dropped it on as often as not.
   */
  labelPosition?: AnnotationLabelPosition
  /** One of the app's colour names, or a CSS colour for anything custom. */
  color?: string
  /**
   * How the mark is drawn, over and above its colour. Every field is
   * optional and falls back to `ANNOTATION_STYLE_DEFAULTS`, so a mark made
   * before any of this existed still draws exactly as it did.
   */
  strokeWidth?: number
  strokeOpacity?: number
  strokeStyle?: AnnotationStrokeStyle
  /** Open shapes only: how the ends of the stroke are finished. */
  strokeCap?: AnnotationStrokeCap
  /** Areas only. Defaults to the mark's own colour. */
  fillColor?: string
  fillOpacity?: number
  /** Pins only: the plate's radius, in pixels. */
  markerSize?: number
  /**
   * Pins only: which of the app's marker shapes the pin wears.
   *
   * A disc says "a place is here"; a square says "this is a station", which is
   * the distinction the basemap already draws between a shop and a transit
   * stop; a bare glyph is the quiet one, for a canvas already carrying a lot.
   * See `lib/map-marker`.
   */
  markerShape?: MarkerShape
  labelSize?: number
  /** Text only. Defaults to a halo. */
  textBackground?: AnnotationTextBackground
  /**
   * Pin only: the glyph drawn in the marker. A lucide icon name, or absent
   * for a plain dot.
   */
  icon?: string | null
  /**
   * Whether the label is drawn on the map. Separate from having one: naming a
   * shape so you can find it in the list is a different act from labelling it
   * for a reader, and conflating them means every named thing shouts.
   */
  labelVisible?: boolean
  visible?: boolean
}

/**
 * The map appearance a canvas asks for while it is open.
 *
 * A canvas is a composed view: a hiking map wants terrain and no transit
 * labels, a transit map wants the opposite, and neither should mean changing
 * the settings you keep for everything else. These override the app's own
 * while the canvas is being looked at, and are handed back on the way out.
 */
export interface CanvasMapSettings {
  objects3d: boolean
  terrain3d: boolean
  hdRoads: boolean
  indoorMaps: boolean
  poiLabels: boolean
  roadLabels: boolean
  transitLabels: boolean
  placeLabels: boolean
}

export const CANVAS_MAP_SETTING_KEYS = [
  'objects3d',
  'terrain3d',
  'hdRoads',
  'indoorMaps',
  'poiLabels',
  'roadLabels',
  'transitLabels',
  'placeLabels',
] as const satisfies readonly (keyof CanvasMapSettings)[]

/**
 * A folder in the stack, holding layers, marks and other folders.
 *
 * Nesting is what makes a big canvas legible — a "Transit" folder with
 * "Rail" and "Bus" inside it — so `children` may name another group. The
 * stack is a tree, and `lib/canvas-stack` is the only thing that walks it.
 */
export interface CanvasGroup {
  id: string
  name: string
  /** Hides everything inside it, whatever each item says for itself. */
  visible: boolean
  /** Folded shut in the panel. Nothing to do with what draws. */
  collapsed?: boolean
  /** Ids of the layers, marks and groups inside, bottom first. */
  children: string[]
}

export interface CanvasBody {
  layers: CanvasLayer[]
  /** Pins, lines and shapes drawn straight onto the canvas. */
  annotations?: CanvasAnnotation[]
  /** Folders in the stack. Their contents live in `children`. */
  groups?: CanvasGroup[]
  /**
   * The one stack, bottom first: layer ids, mark ids and group ids
   * interleaved. Absent on a canvas saved before the two lists merged, which
   * reads as every layer and then every mark — the order they drew in then.
   */
  order?: string[]
  camera?: CanvasCamera
  /** Absent means the canvas follows whatever the app is set to. */
  mapSettings?: CanvasMapSettings
}
