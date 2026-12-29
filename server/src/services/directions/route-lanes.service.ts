import { routingService } from './routing.service'
import { applyLanes, drivingSideFor, lanesProfile, lanesRequest, segmentCountry, type LanedSegment } from '../../lib/directions/route-lanes'
import { oppositeRequest, withDividerLine } from '../../lib/directions/lane-divider'
import { logWarn } from '../../lib/logger'

/**
 * Gives each driven or ridden segment its driving side and, where barrelman
 * has the lanes, the route drawn in them; driving also gets a lane plan per maneuver. A segment
 * barrelman can't answer for keeps what it had.
 */
export async function attachLanes(segments: LanedSegment[], getLanes = routingService.getLanes.bind(routingService)): Promise<void> {
  await Promise.all(
    segments
      .filter(s => lanesProfile(s.mode))
      .map(async segment => {
        segment.drivingSide = drivingSideFor(segmentCountry(segment.edgeSegments))
        const request = lanesRequest(segment)
        if (!request) return
        try {
          const lanes = await getLanes(request)
          if (!lanes) return
          applyLanes(segment, lanes)
          const reverse = oppositeRequest(request, lanes)
          if (!reverse || !segment.laneGeometry) return
          // This optional display detail must never hold up a reroute on a slow provider.
          let timer: ReturnType<typeof setTimeout> | undefined
          try {
            const opposite = await Promise.race([
              getLanes(reverse),
              new Promise<null>(resolve => { timer = setTimeout(() => resolve(null), 180) }),
            ])
            if (opposite) segment.laneGeometry = withDividerLine(segment.laneGeometry, lanes, opposite)
          } finally {
            clearTimeout(timer)
          }
        } catch (error) {
          logWarn(`Lane geometry failed: ${error instanceof Error ? error.message : error}`)
        }
      }),
  )
}
