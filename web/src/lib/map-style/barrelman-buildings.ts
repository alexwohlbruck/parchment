/**
 * Whether Barrelman is serving the 3D buildings yet.
 *
 * The buildings the extrusion draws moved from the basemap to Barrelman's own
 * `buildings_3d` source, because only that one carries `hide_3d` — the flag
 * that says which of a part-mapped building's two footprints is the outline to
 * drop. See `DETAIL_SOURCE` in `detail-layers.ts`.
 *
 * That source has to be created on the Barrelman instance before it answers,
 * and until it does, a style pointed at it draws no buildings at all: the tiles
 * 404 and MapLibre has nothing to extrude. Which is worse than the fault it
 * fixes — a doubled building is at least a building.
 *
 * So one tile is asked for, and the style is rebuilt on whichever answer comes
 * back. An instance that has not been migrated keeps the map it had.
 *
 * That rebuild is a full `setStyle`, which throws away every tile already
 * loaded and asks for them again, and the probe only answers after a round trip
 * to the tile server, by which time the first screen of tiles is in. So the
 * answer is remembered per tile server, and a session starts the style from it
 * and only asks to confirm. With nothing remembered, the style starts on the
 * answer a current Barrelman gives — the `detail` bundle — so a first visit
 * pays for the rebuild only on an instance that turns out not to have it. An
 * instance that loses the source is caught on the next load, not never.
 */

/** Null until the probe has answered; the style reads it as "not yet". */
let available: boolean | null = null

/**
 * Which Barrelman tiles answered: the `detail` bundle, or — on an instance
 * from before bundles — the `buildings_3d` source on its own. The style reads
 * the extrusion from whichever it is.
 */
let answeredBy: string | null = null

/**
 * Whether the last answer says something about the tile server rather than
 * the place. An empty tile is either a source never filled or open water, and
 * the probe cannot tell which; acting on it for this session is harmless, but
 * remembering it would start the next session — in a city, likely — on the
 * basemap, and pay for a rebuild when that session's probe says yes.
 */
let conclusive = false

export type BarrelmanBuildingsReply = 'yes' | 'no' | 'empty'

/** Whether a recalled or probed answer is already in place. */
export function barrelmanBuildingsDecided(): boolean {
  return available !== null
}

/** Whether the standing answer is worth keeping for the next session. */
export function barrelmanBuildingsConclusive(): boolean {
  return available !== null && conclusive
}

/** Start the style from `tiles`, unless an answer is already in place. */
export function startBarrelmanBuildingsFrom(tiles: string | null): void {
  if (available !== null) return
  answeredBy = tiles
  available = answeredBy !== null
}

/** Take a probe's reply. Resolves to whether it changed what the style should do. */
export function applyBarrelmanBuildingsReply(
  reply: BarrelmanBuildingsReply,
  tiles: string | null,
): boolean {
  // A failed request is no evidence either way, like an empty tile.
  conclusive = reply !== 'empty'
  const answer = reply === 'yes'
  const changed = answer !== available || (answer && tiles !== answeredBy)
  available = answer
  if (answer) answeredBy = tiles
  return changed
}

/** Whether the style should read buildings from Barrelman rather than the basemap. */
export function barrelmanBuildingsReady(): boolean {
  return available === true
}

/** The Barrelman tiles the buildings come from, once the probe has said yes. */
export function barrelmanBuildingsTiles(): string | null {
  return available === true ? answeredBy : null
}

/** Test seam: force the answer. */
export function setBarrelmanBuildingsReady(value: boolean | null, tiles: string | null = null): void {
  available = value
  answeredBy = tiles
  conclusive = value !== null
}
