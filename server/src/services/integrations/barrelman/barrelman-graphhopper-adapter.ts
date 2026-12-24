import type {
  Coordinate,
  Route,
  RouteLeg,
  RouteEdgeSegment,
  RouteInstruction,
  UnifiedRoute,
  RouteRequest,
} from '../../../types/unified-routing.types'
import { nameSidewalkSteps } from '../../../lib/directions/route-street-names'
import { foldRouteContext } from '../../../lib/directions/route-context'
import { DEFAULT_LANGUAGE, type Language } from '../../../lib/i18n/languages'
import { translate } from '../../../lib/i18n/translate'
import { graphHopperManeuver, graphHopperSigns } from '../../../lib/directions/engines/graphhopper-signs'
import { surfaceCategory } from '../../../lib/directions/engines/osm-surface'

/**
 * Adapter for transforming GraphHopper responses received through the
 * Barrelman `/route` enriched endpoint into the unified routing format.
 *
 * The response payload is a GraphHopper response with additional
 * `edge_segments` and `elevation_stats` fields injected by Barrelman's
 * enriched route service.
 */
export class BarrelmanGraphHopperAdapter {

  adaptRouteResponse(
    data: any,
    request: RouteRequest,
  ): UnifiedRoute {
    const paths = data.paths || []
    if (paths.length === 0) {
      return {
        routes: [],
        metadata: {
          provider: 'barrelman',
          requestId: request.requestId,
          processingTime: 0,
          attribution: ['© GraphHopper routing engine via Barrelman'],
        },
      }
    }

    const routes: Route[] = paths.map((path: any, pathIndex: number) =>
      this.buildRoute(path, request, pathIndex),
    )

    return {
      routes,
      metadata: {
        provider: 'barrelman',
        requestId: request.requestId,
        processingTime: 0,
        attribution: ['© GraphHopper routing engine via Barrelman'],
      },
    }
  }

  private buildRoute(
    path: any,
    request: RouteRequest,
    pathIndex: number,
  ): Route {
    const coordinates: number[][] = path.points?.coordinates || []
    const geometry: Coordinate[] = coordinates.map(([lon, lat, elevation]) => ({
      lat,
      lng: lon,
      elevation: elevation ?? undefined,
    }))

    const edgeSegments: RouteEdgeSegment[] | undefined = foldRouteContext(
      path.edge_segments?.map((seg: any) => ({
        startDistance: seg.startDistance,
        endDistance: seg.endDistance,
        surface: surfaceCategory(seg.surface),
        roadClass: this.normalizeRoadClass(seg.roadClass),
        // Populate `use` from roadClass for road-type chart compatibility
        use: this.roadClassToUse(seg.roadClass),
        roadEnvironment: seg.roadEnvironment,
        roadAccess: seg.roadAccess,
        bikeNetwork: this.normalizeBikeNetwork(seg.bikeNetwork),
        getOffBike: seg.getOffBike,
        smoothness: seg.smoothness,
        trackType: seg.trackType,
        averageSlope: seg.averageSlope,
        maxSlope: seg.maxSlope,
        averageSpeed: seg.averageSpeed,
        speedLimit: seg.speedLimit,
        bikePriority: seg.bikePriority,
        bikeSuitability: seg.bikeSuitability,
        bikeFacility: seg.bikeFacility,
        crossing: seg.crossing,
        osmWayId: seg.osmWayId,
        country: seg.country,
        streetName: seg.streetName,
        streetNameSource: seg.streetNameSource,
        crossingName: seg.crossingName,
        plaza: seg.plaza,
        crossingIsland: seg.crossingIsland,
        buttonOperated: seg.buttonOperated,
        crossingDiagonal: seg.crossingDiagonal,
        passage: seg.passage,
        cyclewaySide: seg.cyclewaySide,
        entrance: seg.entrance,
        level: seg.level,
        conveying: seg.conveying,
        elevator: seg.elevator,
      })),
      path,
    )

    const bbox = path.bbox || [0, 0, 0, 0]

    const leg: RouteLeg = {
      startWaypoint: request.waypoints[0],
      endWaypoint: request.waypoints[request.waypoints.length - 1],
      mode: request.mode,
      distance: path.distance || 0,
      duration: (path.time || 0) / 1000, // ms → s
      geometry,
      instructions: nameSidewalkSteps(
        (path.instructions || []).map((instr: any) => this.buildRouteInstruction(instr, geometry)),
        edgeSegments,
        this.onto(request.language),
      ),
      // Elevation data
      totalElevationGain: path.elevation_stats?.totalGain ?? path.ascend,
      totalElevationLoss: path.elevation_stats?.totalLoss ?? path.descend,
      maxElevation: path.elevation_stats?.maxElevation,
      minElevation: path.elevation_stats?.minElevation,
      // Per-edge data
      edgeSegments,
      ...(path.structures && { structures: path.structures }),
    }

    return {
      id: `barrelman-graphhopper-${Date.now()}-${pathIndex}`,
      summary: {
        totalDistance: path.distance || 0,
        totalDuration: (path.time || 0) / 1000,
        departureTime: request.departureTime,
        arrivalTime: request.departureTime
          ? new Date(request.departureTime.getTime() + (path.time || 0))
          : undefined,
      },
      legs: [leg],
      geometry,
      boundingBox: [bbox[0], bbox[1], bbox[2], bbox[3]],
      provider: 'barrelman',
      createdAt: new Date(),
    }
  }

  private onto(language: Language = DEFAULT_LANGUAGE) {
    const t = translate(language)
    return (action: string, road: string) => t('routing.onto', { action, road })
  }

  private buildRouteInstruction(
    instr: any,
    geometry: Coordinate[],
  ): RouteInstruction {
    const intervalStart = instr.interval?.[0] ?? 0
    const coordinate = geometry[intervalStart] || { lat: 0, lng: 0 }

    return {
      ...graphHopperManeuver(instr.sign),
      text: instr.text || '',
      coordinate,
      distance: instr.distance || 0,
      duration: (instr.time || 0) / 1000,
      streetName: instr.street_name || undefined,
      streetRef: instr.street_ref || undefined,
      exitNumber: instr.exit_number ?? undefined,
      ...graphHopperSigns(instr),
    }
  }

  /**
   * Normalize GraphHopper road_class (uppercase) to lowercase for frontend.
   */
  private normalizeRoadClass(roadClass: string | undefined): string {
    if (!roadClass || roadClass === 'missing') return 'unknown'
    return roadClass.toLowerCase()
  }

  /**
   * Map GraphHopper road_class to the frontend's expected `use` field.
   * GH road_class covers road types that Valhalla split across `use` + `road_class`.
   */
  private roadClassToUse(roadClass: string | undefined): string {
    if (!roadClass || roadClass === 'missing') return 'road'
    const rc = roadClass.toLowerCase()
    switch (rc) {
      case 'cycleway': return 'cycleway'
      case 'footway': return 'footway'
      case 'path': return 'footway'
      case 'steps': return 'steps'
      case 'track': return 'track'
      case 'living_street': return 'living_street'
      case 'residential': return 'residential'
      case 'service': return 'service_other'
      case 'unclassified': return 'unclassified'
      case 'tertiary': case 'tertiary_link': return 'tertiary'
      case 'secondary': case 'secondary_link': return 'secondary'
      case 'primary': case 'primary_link': return 'primary'
      case 'trunk': case 'trunk_link': return 'trunk'
      case 'motorway': case 'motorway_link': return 'motorway'
      default: return 'road'
    }
  }

  /**
   * Normalize GraphHopper bike_network values.
   */
  private normalizeBikeNetwork(bikeNetwork: string | undefined): string {
    if (!bikeNetwork || bikeNetwork === 'missing') return 'unknown'
    return bikeNetwork.toLowerCase()
  }
}
