type Rgb = [number, number, number]

export type DeckPalette = {
  surface: Rgb
  concrete: Rgb
  parapet: Rgb
  /** A rail deck's surface. */
  track: Rgb
  /** The top of a road deck that has its carriageway laid on it: beside the carriageway the colour of the ground's paths, as its sidewalks are. */
  deck: Rgb
  /** Below street zoom, a deck's surface: the basemap's colour for its minor, major and highway roads, and paths. */
  lowRoad: Rgb
  lowMajor: Rgb
  lowHighway: Rgb
  lowPath: Rgb
  /** A sidewalk or footpath laid on a deck, and a rail. */
  walkway: Rgb
  rail: Rgb
  white: [number, number, number]
  yellow: [number, number, number]
  green: [number, number, number]
  red: [number, number, number]
  route: [number, number, number]
  routeCasing: [number, number, number]
  travelled: [number, number, number]
  travelledCasing: [number, number, number]
}

export type RouteMeasure = (lngLat: [number, number], from: number) => number

/** Metres along a route, from and to. */
export type RouteSpan = [start: number, end: number]

/** What the decks know of a route source beyond its line. */
export type RouteTrack = {
  /** Metres along the route at a lng/lat, searched on from `from`, so its travelled part can be drawn apart. */
  measure: RouteMeasure
  /** Metres right of its line the route is drawn. */
  offset?: number
  /** Whether the route may ride a deck at a distance along it; by default anywhere a deck runs its way. */
  rides?: (metres: number) => boolean
  /** Hears the stretches laid over decks each time they are laid again. */
  laid?: (spans: RouteSpan[]) => void
}

export type DeckSources = {
  profiles: { source: string; layer: string }
  /** Source ids whose lines are routes to lay over decks. */
  routes: () => string[]
  track?: (source: string) => RouteTrack | null
  /** Whether the lane-level roads are drawn: without them a deck keeps the basemap's road colours at every zoom. */
  hd?: () => boolean
}

export type Point = [number, number]

export type Piece = {
  points: Point[]
  /** OSM `layer`, at least 1 for a bridge. */
  layer: number
  /** Carriageway width in metres. */
  width: number
  kind: 'road' | 'rail' | 'path'
  /** Zoom and bounds of the tile the piece came from. */
  zoom?: number
  tile?: Bounds
  /** A road's class, `_link` for a slip road. */
  road?: string
}

export type Chain = Piece & {
  /** Whether each end meets a way on the ground. */
  grounded: [boolean, boolean]
  /** Metres from the centreline to the deck's left and right edges: the widest, where they vary. */
  edges: [number, number]
  /** Metres from the centreline to the left and right edges at each vertex, for a deck following its outline. */
  sides?: [number[], number[]]
  /** Metres each side stops short of the start and end: [start left, start right, end left, end right], negative running on past. */
  caps?: [number, number, number, number]
}

export type Bounds = { minX: number; minY: number; maxX: number; maxY: number }

/**
 * Triangles for the GPU. Where `low`, `bias` and `spread` are kept, every
 * vertex has them: its colour below street zoom, metres it is drawn toward the
 * eye, and for a painted line's vertex the way out from the line's middle
 * (mercator units a metre) with its half width in metres.
 */
/** `lift`: metres per unit of terrain exaggeration past 1 a vertex rises, where it stands its true height over the exaggerated ground. */
export type Mesh = { position: number[]; normal: number[]; color: number[]; low?: number[]; bias?: number[]; spread?: number[]; lift?: number[] }

/** A drawn segment of a deck's top: its four corners, as mercator x, y and metres up. */
export type Top = [number[], number[], number[], number[]]

/**
 * A solved deck as things are laid on it; `bias` per point and `low` as in `Mesh`, `ground` beneath each point,
 * `sidewalks` where its top beside its carriageway is already drawn as walkway.
 */
export type DeckSurface = { points: Point[]; z: number[]; d: number[]; width: number; bounds?: Bounds; bias?: number[]; low?: number[]; ground?: number[]; lift?: number[]; kind?: Piece['kind']; edges?: [Point[], Point[]]; tops?: Top[]; sidewalks?: boolean; roofed?: boolean }

/** A point over a deck: which deck, how far off its centreline, its height there, and the segment beneath. */
export type Hit = { deck: number; distance: number; z: number; segment: number; t: number }

/** A way near a deck, and its half width in metres. */
export type UnderWay = { points: Point[]; half: number; bounds: Bounds }
