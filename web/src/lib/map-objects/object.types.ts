import { Births } from '@/lib/map-objects/births'

/**
 * Colours by role. A `<role>-alt` entry is the colour an instance with a full
 * `tint` moves toward, so a stand of trees varies in hue as well as value.
 */
export type ObjectPalette = Record<string, [number, number, number]>

/** One object read out of the source, in the units the shader wants. */
export type ObjectInstance = {
  lng: number
  lat: number
  /** Metres. */
  height: number
  /** Metres per model unit across: the height, to keep the model's proportions. */
  spread: number
  /** Metres across, where it was measured; overrides `spread` using the model's own width. */
  width?: number
  /** Metres along the model's x, stretching it to span a segment; see `modelLength`. */
  length?: number
  /** Radians. */
  heading: number
  /** Multiplier on the model's own colours. */
  shade: number
  /** How far toward each role's alternate colour, 0-1. Defaults to none. */
  tint?: number
  /** Which model to draw it with. */
  model: string
  /**
   * Follow the ground along `length`, and `across` metres the other way, rather
   * than standing level at one height. For spans long enough to cross a slope.
   */
  conform?: true | { across: number }
  /** Metres the +x end of `length` stands above the other, on top of any slope in the ground. */
  rise?: number
}

export type ObjectSourceSpec = {
  source: string
  sourceLayer: string
  /** Below this the objects are too small to be worth the draw. */
  minzoom: number
  /**
   * Where a feature puts its objects. Points give one; lines are walked, which
   * is how a `tree_row` becomes a row of trees.
   */
  positions?: (feature: any) => Array<[number, number]>
  /** Turns one position into an instance, or null to skip it. */
  toInstance: (feature: any, lng: number, lat: number, index: number) => ObjectInstance | null
  /** Runs once per gather, before any feature, with the map. */
  prepare?: (map: any, spec: ObjectSourceSpec) => void
  /** Heavy setup run after `prepare` a step at a time, so a gather can yield between steps. */
  prepareSteps?: () => Iterable<void>
  /** False when one feature arrives as several tile pieces that must all be kept. Defaults to true. */
  distinct?: boolean
  /** Whether the objects depend on the view, so a pan has to gather again. */
  followsView?: boolean
  /** Whether a newly placed object grows in, as a plant does, rather than appearing whole. */
  grows?: boolean
  /** Most objects this spec may place, keeping those nearest the view centre. */
  budget?: number
  /**
   * How an instance meets a bridge deck: stands on one it runs `along`, as a wire does, or at a `point` on one; or keeps
   * `clear` of one, left out where a deck passes too close over it, as a wall under a low deck or beside one in the ground's data.
   */
  deck?: (instance: ObjectInstance) => 'along' | 'point' | 'clear' | null
}

/** The height a deck gives an object at a point, in the terrain's metres; `along` is a linear object's direction, east and south. Null for the ground. */
export type StandOn = (lng: number, lat: number, along?: [number, number]) => number | null

/** A deck's surface over a point, in the terrain's metres, or null. */
export type SurfaceAt = (lng: number, lat: number) => number | null

/**
 * One object, with everything that does not depend on where the camera is
 * already worked out.
 *
 * Mercator position and the metres-to-mercator scale are held here because
 * they are the expensive part — `MercatorCoordinate.fromLngLat` twice per
 * object, plus the tag parsing and hashing behind `toInstance` — and none of it
 * changes when you pan. Only the near/far choice does.
 */
export type Placed = {
  instance: ObjectInstance
  x: number
  y: number
  /** Ground height in mercator units, which is how an object stands on terrain. */
  z: number
  perMetre: number
  /** Ground slope, east and south; see `groundPlane`. */
  gx: number
  gy: number
  /** Metres the deck it stands on is over the ground. */
  raised?: number
  /** Where a plant that grows in stands, and its source's record of births, so it keeps its entrance from one gather to the next. */
  key?: number
  births?: Births
  /** When it was placed, on the layer's clock; long ago for anything that does not grow in. */
  born?: number
  /** When it started to leave, on the layer's clock; unset while it stands. */
  died?: number
  /** When a gather first missed it while it was still in view; it lingers a moment in case it comes straight back. */
  missingSince?: number
}
