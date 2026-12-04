import type {
  Coordinate,
  RouteEdgeSegment,
  RouteHazard,
  RouteHazardKind,
} from '../../../types/unified-routing.types'
import { HazardSegment } from './hazard-path'
import { isPremiumHazard } from './premium-hazard'

const ROUGH_SURFACES = new Set(['gravel', 'dirt', 'sand', 'ground', 'grass', 'unpaved', 'mud', 'cobblestone', 'sett', 'pebblestone'])

const ROUGH_SMOOTHNESS = new Set(['bad', 'very_bad', 'horrible', 'very_horrible', 'impassable'])

function crossingHazard(mode: string, crossing: string): { kind: RouteHazardKind; severity: RouteHazard['severity'] } | null {
  switch (crossing) {
    case 'railway':
    case 'railway_barrier':
      return { kind: 'rail_crossing', severity: crossing === 'railway' ? 'high' : 'medium' }
    case 'traffic_signals':
      return { kind: 'traffic_signals', severity: 'low' }
    case 'uncontrolled':
      return mode === 'driving'
        ? { kind: 'crosswalk', severity: 'high' }
        : { kind: 'uncontrolled_crossing', severity: 'high' }
    case 'marked':
    case 'unmarked':
      return { kind: 'crosswalk', severity: mode === 'driving' ? 'high' : 'medium' }
    default:
      return null
  }
}

export const PATHS = new Set(['footway', 'path', 'pedestrian', 'cycleway', 'steps', 'track', 'bridleway'])

/**
 * A road carries the crossing tag of every junction it passes through, from the edge's start. Someone walking or riding
 * along it isn't crossing it, and the junction's own signal reaches them from barrelman's points.
 */
function crossedByOthers(mode: string, edge: RouteEdgeSegment, kind: RouteHazardKind): boolean {
  if (mode === 'driving' || !edge.roadClass || PATHS.has(edge.roadClass)) return false
  return kind !== 'rail_crossing'
}

export function edgeHazards(segment: HazardSegment, at: (d: number) => Coordinate, freezing: boolean): RouteHazard[] {
  const hazards: RouteHazard[] = []
  const push = (edge: RouteEdgeSegment, kind: RouteHazardKind, severity: RouteHazard['severity'], options: { stretch?: boolean; variant?: string } = {}) => {
    hazards.push({
      kind,
      severity,
      startDistance: edge.startDistance,
      ...(options.stretch && { endDistance: edge.endDistance }),
      coordinate: at(edge.startDistance),
      ...(options.variant && { variant: options.variant }),
      ...(isPremiumHazard(kind) && { premium: true }),
    })
  }

  for (const edge of segment.edgeSegments ?? []) {
    if (edge.crossing) {
      const crossing = crossingHazard(segment.mode, edge.crossing.toLowerCase())
      if (crossing && !crossedByOthers(segment.mode, edge, crossing.kind)) push(edge, crossing.kind, crossing.severity, { variant: edge.crossing.toLowerCase() })
    }
    switch (edge.roadEnvironment) {
      case 'tunnel':
        if (segment.mode !== 'walking') push(edge, 'tunnel', 'low', { stretch: true })
        break
      case 'ford':
        push(edge, 'ford', 'high')
        break
      case 'ferry':
        push(edge, 'ferry', 'low', { stretch: true })
        break
      case 'bridge':
        if (freezing && segment.mode !== 'walking') push(edge, 'icy_bridge', 'high', { stretch: true })
        break
    }
    if (edge.roadClass === 'steps' && segment.mode !== 'driving') push(edge, 'steps', 'medium', { stretch: true })
    if ((edge.roadClass === 'living_street' || edge.roadClass === 'pedestrian') && segment.mode !== 'walking') {
      push(edge, 'shared_space', 'medium', { stretch: true })
    }
    if (segment.mode === 'cycling' && edge.getOffBike) push(edge, 'dismount', 'low', { stretch: true })
    if (segment.mode !== 'walking' && ((edge.surface && ROUGH_SURFACES.has(edge.surface)) || (edge.smoothness && ROUGH_SMOOTHNESS.has(edge.smoothness)))) {
      push(edge, 'rough_surface', 'low', { stretch: true, variant: edge.surface })
    }
  }
  return hazards
}
