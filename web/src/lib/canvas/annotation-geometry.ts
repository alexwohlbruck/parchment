import * as turf from '@turf/turf'
import type { Position } from 'geojson'
import { type AnnotationTool } from '@/types/canvas.types'

/** Circle geometry is approximated by a ring; 64 steps reads as smooth. */
export const CIRCLE_STEPS = 64

/**
 * How far a point may be moved to simplify a stroke, in degrees. Small
 * enough to keep the shape, large enough to drop the jitter a hand leaves
 * at speed.
 */
const DOODLE_TOLERANCE = 0.00002

/** Web Mercator metres, where a rectangle's corners can be found with vectors. */
const merc = (position: Position) =>
  turf.toMercator(position as [number, number]) as Position

const wgs = (position: Position) =>
  turf.toWgs84(position as [number, number]) as Position

/**
 * A point partway along the straight line between two positions, measured in
 * the projected space the map draws in.
 *
 * The renderer joins two coordinates with a line that is straight in Web
 * Mercator, not on screen — on a globe, and anywhere near the poles, that is
 * a curve. Anything painting the same geometry by hand has to walk the same
 * path or it will not sit on top of what the map drew.
 */
export function mercatorLerp(a: Position, b: Position, t: number): Position {
  const [ax, ay] = merc(a)
  const [bx, by] = merc(b)
  return wgs([ax + (bx - ax) * t, ay + (by - ay) * t])
}

/**
 * The corners of a rectangle, closed.
 *
 * Three positions describe one at any angle: the first two are a baseline,
 * and the third sets how deep the rectangle runs from it. Two positions are
 * read as opposite corners of an upright one — which is what rectangles drawn
 * before they could be angled still hold.
 */
export function rectangleRing(positions: Position[]): Position[] {
  const [a, b, c] = positions
  if (!c) {
    const [x1, y1] = a
    const [x2, y2] = b
    return [
      [x1, y1],
      [x2, y1],
      [x2, y2],
      [x1, y2],
      [x1, y1],
    ]
  }

  const [ax, ay] = merc(a)
  const [bx, by] = merc(b)
  const [cx, cy] = merc(c)
  const length = Math.hypot(bx - ax, by - ay) || 1
  // The baseline, and the direction at right angles to it.
  const [ux, uy] = [(bx - ax) / length, (by - ay) / length]
  const [nx, ny] = [-uy, ux]
  // How far the third click sits off the baseline, signed so the rectangle
  // opens towards it.
  const depth = (cx - bx) * nx + (cy - by) * ny

  return [
    [ax, ay],
    [bx, by],
    [bx + nx * depth, by + ny * depth],
    [ax + nx * depth, ay + ny * depth],
    [ax, ay],
  ].map(wgs)
}

/** The bearing a rectangle's baseline runs along, and how long it is. */
function baseline(a: Position, b: Position) {
  const [ax, ay] = merc(a)
  const [bx, by] = merc(b)
  return { length: Math.hypot(bx - ax, by - ay), ax, ay, bx, by }
}

/** Angles that shift snaps a line to, the way every drawing tool does it. */
const SNAP_DEGREES = 15

/**
 * Radii worth landing on exactly. A circle drawn to "about 500 m" is nearly
 * always meant to be 500 m, so shift makes it so.
 */
function niceRadius(meters: number): number {
  if (meters <= 0) return meters
  const magnitude = 10 ** Math.floor(Math.log10(meters))
  const steps = [1, 2, 2.5, 5, 10].map(step => step * magnitude)
  return steps.reduce((best, step) =>
    Math.abs(step - meters) < Math.abs(best - meters) ? step : best,
  )
}

/**
 * Where a click lands once shift has had its say.
 *
 * Shift constrains rather than snaps to anything on the map: a rectangle's
 * baseline runs at a round angle, its depth matches its length to make a
 * square, and a circle takes a round radius.
 */
export function constrainPosition(
  tool: AnnotationTool,
  positions: Position[],
  cursor: Position,
): Position {
  if (tool === 'rectangle' && positions.length === 1) {
    // The baseline: hold the angle to 15° steps.
    const from = positions[0]
    const bearing = turf.bearing(turf.point(from), turf.point(cursor))
    const snapped = Math.round(bearing / SNAP_DEGREES) * SNAP_DEGREES
    const distance = turf.distance(from, cursor, { units: 'meters' })
    return turf.destination(turf.point(from), distance, snapped, {
      units: 'meters',
    }).geometry.coordinates
  }

  if (tool === 'rectangle' && positions.length === 2) {
    // The depth: match the baseline's length, so the rectangle is a square.
    const { length, ax, ay, bx, by } = baseline(positions[0], positions[1])
    if (!length) return cursor
    const [nx, ny] = [-(by - ay) / length, (bx - ax) / length]
    const [cx, cy] = merc(cursor)
    const depth = (cx - bx) * nx + (cy - by) * ny
    const square = Math.sign(depth || 1) * length
    return wgs([bx + nx * square, by + ny * square])
  }

  if (tool === 'circle' && positions.length === 1) {
    const centre = positions[0]
    const radius = niceRadius(
      turf.distance(centre, cursor, { units: 'meters' }),
    )
    const bearing = turf.bearing(turf.point(centre), turf.point(cursor))
    return turf.destination(turf.point(centre), radius, bearing, {
      units: 'meters',
    }).geometry.coordinates
  }

  if (tool === 'line' || tool === 'polygon' || tool === 'route') {
    const from = positions[positions.length - 1]
    if (!from) return cursor
    const bearing = turf.bearing(turf.point(from), turf.point(cursor))
    const snapped = Math.round(bearing / SNAP_DEGREES) * SNAP_DEGREES
    const distance = turf.distance(from, cursor, { units: 'meters' })
    return turf.destination(turf.point(from), distance, snapped, {
      units: 'meters',
    }).geometry.coordinates
  }

  return cursor
}

/**
 * A freehand stroke, tidied.
 *
 * A hand drawing on a trackpad produces both too many points and shaky ones.
 * Simplifying first drops the redundancy, then one pass of Chaikin's corner
 * cutting rounds what's left — which is what makes a drawn line read as
 * deliberate rather than nervous. Doing it in that order matters: smoothing
 * a dense noisy path just makes a dense smooth-looking noisy path.
 */
export function smoothStroke(positions: Position[]): Position[] {
  if (positions.length < 3) return positions

  const simplified = turf.simplify(turf.lineString(positions), {
    tolerance: DOODLE_TOLERANCE,
    highQuality: true,
  }).geometry.coordinates

  if (simplified.length < 3) return simplified

  // Chaikin: replace each corner with two points a quarter in from either
  // side, so the path bends where it used to turn.
  const smoothed: Position[] = [simplified[0]]
  for (let i = 0; i < simplified.length - 1; i++) {
    const [ax, ay] = simplified[i]
    const [bx, by] = simplified[i + 1]
    smoothed.push([ax + (bx - ax) * 0.25, ay + (by - ay) * 0.25])
    smoothed.push([ax + (bx - ax) * 0.75, ay + (by - ay) * 0.75])
  }
  smoothed.push(simplified[simplified.length - 1])

  // Chaikin doubles the points, and most of the new ones sit on straight runs
  // where they buy nothing. A canvas is saved whole and encrypted whole, so a
  // stroke that keeps every one of them is paid for on every save.
  if (smoothed.length < 3) return smoothed
  return turf.simplify(turf.lineString(smoothed), {
    tolerance: DOODLE_TOLERANCE / 2,
    highQuality: true,
  }).geometry.coordinates
}
