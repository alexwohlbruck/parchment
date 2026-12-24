import type { RouteLeg } from '../../../types/unified-routing.types'

/** The parts of a segment that come from its routed leg. */
export function routedLegFields(leg: RouteLeg) {
  return {
    duration: leg.duration,
    distance: leg.distance,
    geometry: leg.geometry,
    instructions: leg.instructions,
    totalElevationGain: leg.totalElevationGain,
    totalElevationLoss: leg.totalElevationLoss,
    maxElevation: leg.maxElevation,
    minElevation: leg.minElevation,
    edgeSegments: leg.edgeSegments,
    ...(leg.structures && { structures: leg.structures }),
  }
}
