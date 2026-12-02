/**
 * The 3D object scene: what is drawn, from which models, in which colours.
 *
 * One place to add the next object type. A new one needs three things — a tile
 * source (barrelman's `create-detail-views.sql`), a `.glb` whose materials are
 * named by role, and a spec saying how a feature becomes an instance — and then
 * it is listed here.
 */
import type { FlavorId } from '@/lib/map-style/build'
import { type ObjectPalette, type ObjectSourceSpec } from './object-layer'
import models from './models.json'
import pack from './model-pack.json'
import { TREE_MODELS, TREE_OBJECTS, TREE_ROW_OBJECTS } from './trees'
import { FURNITURE_MODELS, FURNITURE_OBJECTS } from './furniture'
import { SPORT_MODELS, SPORT_OBJECTS } from './sports'
import { GOLF_MODELS, GOLF_OBJECTS } from './golf'
import { FOREST_OBJECTS } from './forest'
import { LINE_MODELS, LINE_OBJECTS } from './lines'
import { POWER_MODELS } from './power'
import { AREA_MODELS, AREA_OBJECTS } from './areas'
import { SOLAR_MODELS, SOLAR_OBJECTS } from './solar'
import { FIXTURE_MODELS, FIXTURE_OBJECTS } from './fixtures'
import { INDOOR_FLIGHT_MODELS } from './indoor-flights'
import { MIDSUMMER, rampAt, seasonRamps } from './seasons'

export const OBJECT_SPECS: ObjectSourceSpec[] = [
  TREE_OBJECTS,
  TREE_ROW_OBJECTS,
  FURNITURE_OBJECTS,
  SPORT_OBJECTS,
  GOLF_OBJECTS,
  FOREST_OBJECTS,
  LINE_OBJECTS,
  AREA_OBJECTS,
  SOLAR_OBJECTS,
  FIXTURE_OBJECTS,
]

/**
 * Every model file, from the manifest the build writes.
 *
 * Read rather than derived: not every model earns a far variant — a
 * 24-triangle bin is already cheaper than any proxy of it — and asking for one
 * that was skipped is a 404 that takes the whole layer down with it.
 */
export const OBJECT_MODELS: Record<string, string> = Object.fromEntries(
  Object.keys(models).filter(name => !(name in INDOOR_FLIGHT_MODELS)).map(name => [name, `/models/${name}.glb`]),
)

/** All of `OBJECT_MODELS` in one file; see `model-pack.mjs`. */
export const OBJECT_MODEL_PACK = `/models/${pack.file}`

/**
 * Which models are solids, and may therefore be drawn with back faces culled.
 *
 * Culling is what stops a crown shattering in the plan view, where the depth
 * buffer cannot separate its front from its back — but it is only safe on a
 * mesh with an inside. Four of the vendored trees are not: their fronds and
 * skirts share edges between three and four triangles at a time, which has no
 * consistent inside, so they are drawn double-sided. They are also single
 * layers of geometry, so there is nothing there for the depth buffer to get
 * wrong. The build script works this out per model; see `isSolid`.
 */
export const OBJECT_SOLID: Record<string, boolean> = models

/** The models a catalogue entry names, for the tests to check against. */
export const CATALOGUE_MODELS = { ...TREE_MODELS, ...FURNITURE_MODELS, ...SPORT_MODELS, ...GOLF_MODELS, ...LINE_MODELS, ...POWER_MODELS, ...AREA_MODELS, ...SOLAR_MODELS, ...FIXTURE_MODELS }

/**
 * Role colours, per flavor.
 *
 * An object has to belong to the ground it stands on. The same green that
 * reads as a tree against pale daylight land reads as a hole cut in the night
 * map, so the dark flavor takes everything down — less saturated and several
 * steps darker, the way real foliage looks under a streetlight rather than the
 * way it looks at noon. The layer resolves them per draw rather than baking them
 * in: switching theme is a uniform, not a reload.
 *
 * Colours are plain sRGB triples, written straight to the screen: nothing in
 * the pipeline linearises them. Leaves change with the season and live in
 * `seasons.ts`; each carries an `-alt`, the colour an instance moves toward with
 * its `tint`, so a street of trees varies in hue and not only in value. The
 * shader darkens a crown's underside on top of this, so the named colour is
 * roughly what the sunlit top of a tree reads as.
 */
export const OBJECT_PALETTE: Record<FlavorId, ObjectPalette> = {
  light: {
    bark: [0.56, 0.45, 0.36],
    // A palm's trunk is grey, not brown: ringed, fibrous, and pale as concrete
    // on a royal palm.
    'palm-bark': [0.62, 0.58, 0.52],
    metal: [0.3, 0.36, 0.33],
    wood: [0.62, 0.47, 0.31],
    paint: [0.22, 0.47, 0.36],
    interior: [0.16, 0.18, 0.17],
    bench: [0.88, 0.8, 0.68],
    bin: [0.35, 0.37, 0.4],
    recycling: [0.22, 0.36, 0.56],
    spray: [0.92, 0.96, 1],
    stone: [0.8, 0.78, 0.74],
    water: [0.55, 0.72, 0.82],
    lamp: [1, 0.95, 0.82],
    panel: [0.95, 0.94, 0.91],
    thatch: [0.74, 0.64, 0.48],
    net: [0.45, 0.48, 0.48],
    tape: [0.97, 0.97, 0.95],
    rim: [0.88, 0.42, 0.18],
    frame: [0.97, 0.97, 0.96],
    goalpost: [0.96, 0.8, 0.22],
    pennant: [0.8, 0.3, 0.26],
    wire: [0.38, 0.39, 0.41],
    mesh: [0.72, 0.74, 0.74],
    pv: [0.26, 0.34, 0.5],
    lattice: [0.66, 0.68, 0.7],
    housing: [0.2, 0.21, 0.21],
    steel: [0.36, 0.38, 0.4],
    reflector: [0.96, 0.8, 0.22],
    'lens-red': [0.9, 0.24, 0.2],
    'lens-amber': [0.98, 0.7, 0.2],
    'lens-green': [0.24, 0.78, 0.52],
    sign: [0.97, 0.97, 0.95],
  },
  dark: {
    bark: [0.17, 0.14, 0.12],
    'palm-bark': [0.2, 0.19, 0.17],
    metal: [0.2, 0.23, 0.26],
    wood: [0.24, 0.18, 0.13],
    paint: [0.12, 0.23, 0.17],
    interior: [0.06, 0.07, 0.07],
    bench: [0.36, 0.32, 0.27],
    bin: [0.16, 0.17, 0.19],
    recycling: [0.1, 0.16, 0.26],
    spray: [0.7, 0.78, 0.84],
    stone: [0.3, 0.3, 0.29],
    water: [0.13, 0.2, 0.26],
    lamp: [1, 0.86, 0.58],
    panel: [0.42, 0.42, 0.4],
    thatch: [0.25, 0.21, 0.16],
    net: [0.2, 0.22, 0.22],
    tape: [0.6, 0.6, 0.58],
    rim: [0.55, 0.27, 0.12],
    frame: [0.62, 0.62, 0.6],
    goalpost: [0.6, 0.5, 0.16],
    pennant: [0.55, 0.22, 0.19],
    wire: [0.3, 0.31, 0.33],
    mesh: [0.3, 0.31, 0.32],
    pv: [0.22, 0.29, 0.45],
    lattice: [0.32, 0.34, 0.36],
    housing: [0.1, 0.11, 0.11],
    steel: [0.22, 0.23, 0.25],
    reflector: [0.6, 0.5, 0.16],
    'lens-red': [0.86, 0.22, 0.18],
    'lens-amber': [0.92, 0.64, 0.18],
    'lens-green': [0.2, 0.7, 0.46],
    sign: [0.62, 0.62, 0.6],
  },
}

/** Every role's colour for a flavor, the leafy ones as they stand at midsummer; the year moves them in the shader. */
export function objectPalette(flavor: FlavorId): ObjectPalette {
  const leaves = Object.entries(seasonRamps(flavor)).flatMap(([role, ramp]) => {
    return [[role, rampAt(ramp, MIDSUMMER, 0).color], [`${role}-alt`, rampAt(ramp, MIDSUMMER, 1).color]]
  })
  return { ...OBJECT_PALETTE[flavor], ...Object.fromEntries(leaves) }
}

export { ObjectLayer } from './object-layer'
export { DECIDUOUS, MIDSUMMER, dayOfYear, rampAt, seasonRamps, yearAt } from './seasons'
export type { ObjectInstance, ObjectSourceSpec, ObjectPalette } from './object-layer'
