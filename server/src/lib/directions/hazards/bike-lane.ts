import type {
  RouteEdgeSegment,
  RouteHazard,
  RouteHazardKind,
} from '../../../types/unified-routing.types'
import { maneuverNearness } from './curve'
import { PATHS } from './edge'
import { HazardSegment, measure } from './hazard-path'
import { isPremiumHazard } from './premium-hazard'

type LaneState = 'lane' | 'track' | 'none'

const LANE_STATES: Record<string, LaneState> = { lane: 'lane', track: 'track', no: 'none', missing: 'none', shared_lane: 'none' }

/** Either side of a change, the road must stay that way this long for it to be worth saying. */
const LANE_RUN_METERS = 100

const NO_LANE_RUN_METERS = 50

interface LaneRun { state: LaneState; start: number; end: number }

/** Stretches of road with one kind of bike lane; a path, an untagged edge or a gap ends a stretch. */
function laneRuns(edges: RouteEdgeSegment[]): (LaneRun | null)[] {
  const runs: (LaneRun | null)[] = []
  for (const edge of edges) {
    const state = edge.roadClass && !PATHS.has(edge.roadClass) ? LANE_STATES[edge.cycleway?.toLowerCase() ?? ''] : undefined
    const last = runs.at(-1)
    if (!state) {
      if (last) runs.push(null)
      continue
    }
    const joined = last && edge.startDistance - last.end <= 1
    if (joined && last.state === state) {
      last.end = edge.endDistance
      continue
    }
    if (last && !joined) runs.push(null)
    runs.push({ state, start: edge.startDistance, end: edge.endDistance })
  }
  return runs
}

/** Where a road's bike lane ends, or one starts, partway along it rather than at a turn. */
export function bikeLaneChanges(segment: HazardSegment, path: ReturnType<typeof measure>): RouteHazard[] {
  if (segment.mode !== 'cycling') return []
  const nearManeuver = maneuverNearness(segment, path)
  const runs = laneRuns(segment.edgeSegments ?? [])
  const changes: RouteHazard[] = []
  runs.forEach((after, i) => {
    const before = runs[i - 1]
    if (!before || !after || nearManeuver(after.start)) return
    const longer = (run: LaneRun, meters: number) => run.end - run.start >= meters
    const kind: RouteHazardKind | null =
      before.state !== 'none' && after.state === 'none' ? 'bike_lane_end'
        : after.state === 'track' && before.state !== 'track' ? 'bike_track_start'
          : after.state === 'lane' && before.state === 'none' ? 'bike_lane_start'
            : null
    if (!kind) return
    const [laned, bare] = kind === 'bike_lane_end' ? [before, after] : [after, before]
    if (!longer(laned, LANE_RUN_METERS) || !longer(bare, NO_LANE_RUN_METERS)) return
    changes.push({
      kind,
      severity: kind === 'bike_lane_end' ? 'medium' : 'low',
      startDistance: after.start,
      coordinate: path.at(after.start),
      ...(isPremiumHazard(kind) && { premium: true }),
    })
  })
  return changes
}
