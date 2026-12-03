/**
 * The 3D object scene: what is drawn, from which models, in which colours.
 *
 * One place to add the next object type. A new one needs three things — a tile
 * source (barrelman's `create-detail-views.sql`), a `.glb` whose materials are
 * named by role, and a spec saying how a feature becomes an instance — and then
 * it is listed here.
 */
import { type ObjectSourceSpec } from './object-layer'
import models from './models.json'
import pack from './model-pack.json'
import { TREE_MODELS, TREE_OBJECTS, TREE_ROW_OBJECTS } from '@/lib/map-objects/kinds/trees'
import { FURNITURE_MODELS, FURNITURE_OBJECTS } from '@/lib/map-objects/kinds/furniture'
import { SPORT_MODELS, SPORT_OBJECTS } from '@/lib/map-objects/kinds/sports'
import { GOLF_MODELS, GOLF_OBJECTS } from '@/lib/map-objects/kinds/golf'
import { FOREST_OBJECTS } from '@/lib/map-objects/kinds/forest'
import { LINE_MODELS, LINE_OBJECTS } from '@/lib/map-objects/kinds/lines'
import { POWER_MODELS } from '@/lib/map-objects/kinds/power'
import { AREA_MODELS, AREA_OBJECTS } from '@/lib/map-objects/kinds/areas'
import { SOLAR_MODELS, SOLAR_OBJECTS } from '@/lib/map-objects/kinds/solar'
import { FIXTURE_MODELS, FIXTURE_OBJECTS } from '@/lib/map-objects/kinds/fixtures'
import { INDOOR_FLIGHT_MODELS } from '@/lib/map-objects/kinds/indoor-flights'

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
