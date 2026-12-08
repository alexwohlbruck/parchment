import {
  findSegmentToInsert,
  shouldCloseLoop,
  distancePx,
  isClosedPath,
  POINTER_THRESHOLDS,
  type MeasureClick,
  type MeasureThresholds,
  type ProjectFn,
} from '@/lib/measure/measure'
import type { LngLat } from '@/types/map.types'

/** Where a click on a measurement lands: inserted into a segment, closing the loop, or appended. */
export function nextMeasurePoints(
  points: LngLat[],
  click: MeasureClick,
  project: ProjectFn,
  isClosed: boolean,
  thresholds: MeasureThresholds = POINTER_THRESHOLDS,
): LngLat[] | null {
  // Off-screen clicks can't be compared against rendered segments.
  if (!project(click.lngLat)) return [...points, click.lngLat]

  const insert = findSegmentToInsert(points, click, project, thresholds.insertPx)
  if (insert) {
    const start = project(points[insert.segmentIndex])
    const end = project(points[insert.segmentIndex + 1])
    const at = project(insert.point)
    const nearStart = start && at && distancePx(at, start) < thresholds.vertexPx
    const nearEnd = end && at && distancePx(at, end) < thresholds.vertexPx

    // Landing on an existing vertex would insert a duplicate point.
    if (!nearStart && !nearEnd) {
      const next = [...points]
      next.splice(insert.segmentIndex + 1, 0, insert.point)
      return next
    }
  }

  // A closed path has no end to extend, so anything else is a no-op.
  if (isClosed) return null

  if (shouldCloseLoop(points, click, project, thresholds.closePx)) {
    return [...points, { ...points[0] }]
  }

  return [...points, click.lngLat]
}

export type MeasureCrosshairAction =
  | { kind: 'add' | 'close' | 'open'; next: LngLat[] }
  | { kind: 'none'; next: null }

/** What placing at the crosshair would do, so the button can say it before it's pressed. */
export function measureCrosshairAction(
  points: LngLat[],
  at: MeasureClick,
  project: ProjectFn,
  thresholds: MeasureThresholds = POINTER_THRESHOLDS,
): MeasureCrosshairAction {
  const isClosed = isClosedPath(points)
  if (isClosed && shouldCloseLoop(points, at, project, thresholds.closePx)) {
    return { kind: 'open', next: points.slice(0, -1) }
  }
  const next = nextMeasurePoints(points, at, project, isClosed, thresholds)
  if (!next) return { kind: 'none', next: null }
  return { kind: !isClosed && isClosedPath(next) ? 'close' : 'add', next }
}
