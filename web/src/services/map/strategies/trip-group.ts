import { ROUTE_BAND } from '@/lib/map/style/route-band'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { haversineMeters } from '@/lib/geo/geo-line'
import { TripOption as Trip } from '@/types/directions.types'
import type { TripSegmentView as TripSegment } from '@/lib/directions/trip-response'
import { LayerType, MapEngine } from '@/types/map.types'
import { palette } from '@/lib/color/palette'
import { getSegmentColor, getSegmentCaseColor } from '@/lib/directions/segment-colors'
import { type RouteProfileType } from '@/lib/directions/route-profile-colors'
import { replacedTransferWalks, stationWalkFeatures } from '@/lib/transit/station/station-walks'
import { getTravelModeCaseColor, getTravelModeColor } from '@/lib/directions/travel-mode-colors'
import { EXTERIOR_LEVEL, INDOOR_STATE } from '@/lib/map-style/indoor-layers'
import { routeGradientStops } from '@/lib/directions/route-gradient'
import { MapLayerGroup } from '@/services/map/strategies/layer-group'

/**
 * Specialized layer group for trip visualization
 * Extends MapLayerGroup with trip-specific functionality
 */
export class TripGroup extends MapLayerGroup {
  trip: Trip
  private sources: Set<string> = new Set() // Track all sources created by this group

  /** The sources carrying the trip's route lines. */
  routeSources(): string[] {
    return [...this.sources].filter(id => id.includes('-segment-'))
  }
  private _routeProfiles: Map<number, RouteProfileType | null> = new Map()

  constructor(map: MapStrategy, trip: Trip, routeProfile?: RouteProfileType | null) {
    super(map, `trip-${trip.id}`)
    this.trip = trip
    if (routeProfile != null) {
      trip.segments.forEach((_, i) => this._routeProfiles.set(i, routeProfile))
    }
    this.cleanupExistingResources() // Ensure no remnants exist before building
    this.build()
  }

  /**
   * Set the route profile for a single segment and rebuild only that segment's layers.
   */
  setSegmentRouteProfile(segmentIndex: number, profile: RouteProfileType | null): void {
    const current = this._routeProfiles.get(segmentIndex) ?? null
    if (current === profile) return
    this._routeProfiles.set(segmentIndex, profile)
    this._rebuildSegment(segmentIndex)
  }

  /**
   * Trip-wide convenience: apply the same profile (or null) to every segment.
   */
  setRouteProfile(profile: RouteProfileType | null): void {
    this.trip.segments.forEach((_, i) => this.setSegmentRouteProfile(i, profile))
  }

  /**
   * Tear down a single segment's layers + source and re-add with current profile.
   * Uses this.removeLayer (which updates the group's internal layers Map),
   * NOT this.map.removeLayer directly.
   */
  private _rebuildSegment(segmentIndex: number): void {
    const segment = this.trip.segments[segmentIndex]
    if (!segment?.geometry) return

    const layerId = `${this.id}-segment-layer-${segmentIndex}`
    const caseLayerId = `${this.id}-segment-case-layer-${segmentIndex}`
    const sourceId = `${this.id}-segment-${segmentIndex}`

    // Targeted teardown
    this.removeLayer(layerId)
    this.removeLayer(caseLayerId)
    try {
      this.map.removeSource(sourceId)
    } catch (e) {
      // Source might not exist yet — fine
    }
    this.sources.delete(sourceId)

    // Rebuild using the new profile for this segment
    this._addSegmentLayer(segment, segmentIndex)
  }

  /**
   * Clean up any existing layers or sources that might conflict
   */
  private cleanupExistingResources(): void {
    // Clean up any potential remnants with similar IDs
    const potentialLayerIds = [
      ...Array.from({ length: 10 }, (_, i) => `${this.id}-segment-layer-${i}`),
      ...Array.from(
        { length: 10 },
        (_, i) => `${this.id}-connector-layer-${i}`,
      ),
    ]

    const potentialSourceIds = [
      ...Array.from({ length: 10 }, (_, i) => `${this.id}-segment-${i}`),
      ...Array.from({ length: 10 }, (_, i) => `${this.id}-connector-${i}`),
    ]

    // Remove any existing layers
    potentialLayerIds.forEach(layerId => {
      this.map.removeLayer(layerId)
    })

    // Remove any existing sources
    potentialSourceIds.forEach(sourceId => {
      this.map.removeSource(sourceId)
    })
  }

  /**
   * Build all trip visualization layers
   */
  private build(): void {
    const replaced = replacedTransferWalks(this.trip.segments)
    this.trip.segments.forEach((segment, segmentIndex) => {
      if (!segment.geometry) return
      if (!replaced.has(segmentIndex)) this._addSegmentLayer(segment, segmentIndex)

      // Add connector between segments
      if (segmentIndex < this.trip.segments.length - 1) {
        const nextSegment = this.trip.segments[segmentIndex + 1]
        if (!nextSegment.geometry) return
        this._addConnectorLayer(segment, nextSegment, segmentIndex)
      }
    })

    this._addStationWalkLayers()
  }

  /** Walks inside stations, dashed like a path underground; faded off the floor the indoor picker shows. */
  private _addStationWalkLayers(): void {
    const data = stationWalkFeatures(this.trip.segments)
    if (!data.features.length) return
    const sourceId = `${this.id}-station-walks`
    this.map.removeSource(sourceId)
    this.map.addSource(sourceId, { type: 'geojson', data })
    this.sources.add(sourceId)

    const shownLevel = ['global-state', INDOOR_STATE.level]
    const offFloor = [
      'all',
      ['!=', ['coalesce', ['global-state', INDOOR_STATE.venue], 0], 0],
      ['!=', shownLevel, EXTERIOR_LEVEL],
      ['has', 'level'],
      ['!=', ['get', 'level'], shownLevel],
    ]
    const opacity = ['case', offFloor, 0.3, 1]
    const line = (id: string, order: number, paint: Record<string, unknown>) =>
      this.addLayer({
        id,
        groupId: this.id,
        name: `Trip ${this.trip.id} ${id.endsWith('case') ? 'Station Walk Case' : 'Station Walk'}`,
        type: LayerType.CUSTOM,
        showInLayerSelector: true,
        visible: true,
        engine: [MapEngine.MAPLIBRE],
        order,
        configuration: {
          id,
          type: 'line',
          source: sourceId,
          layout: { 'line-join': 'round', 'line-cap': 'butt' },
          paint: { 'line-opacity': opacity, ...paint },
        } as any,
      })
    line(`${this.id}-station-walk-case`, 0, { 'line-color': getTravelModeCaseColor('walking'), 'line-width': 6, 'line-opacity': ['*', opacity, 0.35] })
    line(`${this.id}-station-walk`, 1, { 'line-color': getTravelModeColor('walking'), 'line-width': 4, 'line-dasharray': [1.4, 1] })
  }

  private _addSegmentLayer(segment: TripSegment, segmentIndex: number): void {
    if (!segment.geometry) return

    const profile = this._routeProfiles.get(segmentIndex) ?? null

    // If route profile coloring is active and we have edge segments, render per-edge colored sub-layers
    if (profile && segment.edgeSegments && segment.edgeSegments.length > 0) {
      this._addEdgeColoredLayers(segment, segmentIndex, profile)
      return
    }

    // Default: single-color layer for the whole segment
    this._addSingleColorSegmentLayer(segment, segmentIndex)
  }

  /**
   * Add a single-color line layer for a segment (default behavior)
   */
  private _addSingleColorSegmentLayer(segment: TripSegment, segmentIndex: number): void {
    const sourceId = `${this.id}-segment-${segmentIndex}`
    const layerId = `${this.id}-segment-layer-${segmentIndex}`
    const caseLayerId = `${this.id}-segment-case-layer-${segmentIndex}`

    if (!segment.geometry || !Array.isArray(segment.geometry) || segment.geometry.length === 0) return

    // Ensure source doesn't already exist
    this.map.removeSource(sourceId)

    this.map.addSource(sourceId, {
      type: 'geojson',
      data: {
        type: 'Feature',
        properties: {},
        geometry: {
          type: 'LineString',
          coordinates: segment.geometry.map((c: any) => [c.lng, c.lat]),
        },
      },
    })

    this.sources.add(sourceId)

    // Case layer (border)
    this.addLayer({
      id: caseLayerId,
      groupId: this.id,
      name: `Trip ${this.trip.id} Segment ${segmentIndex} Case`,
      type: LayerType.CUSTOM,
      showInLayerSelector: true,
      visible: true,
      engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
      order: 0,
      configuration: {
        id: caseLayerId,
        type: 'line',
        source: sourceId,
        slot: 'route',
        metadata: ROUTE_BAND,
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: {
          'line-color': getSegmentCaseColor(segment),
          'line-width': 8,
          'line-opacity': 1.0,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any,
    })

    // Main layer
    this.addLayer({
      id: layerId,
      groupId: this.id,
      name: `Trip ${this.trip.id} Segment ${segmentIndex}`,
      type: LayerType.CUSTOM,
      showInLayerSelector: true,
      visible: true,
      engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
      order: 1,
      configuration: {
        id: layerId,
        type: 'line',
        source: sourceId,
        slot: 'route',
        metadata: ROUTE_BAND,
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: {
          'line-color': getSegmentColor(segment),
          'line-width': 6,
          'line-opacity': 1.0,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any,
    })
  }

  /**
   * Render a segment with line-gradient coloring based on edge segment data.
   * Uses a single GeoJSON source with lineMetrics and a `step` expression
   * on `line-progress` — no gaps, no splitting into sub-layers.
   */
  private _addEdgeColoredLayers(
    segment: TripSegment,
    segmentIndex: number,
    profile: RouteProfileType,
  ): void {
    if (!segment.geometry || !Array.isArray(segment.geometry)) return
    const geometry = segment.geometry
    const edgeSegments = segment.edgeSegments!
    const defaultColor = getSegmentColor(segment)
    const defaultCaseColor = getSegmentCaseColor(segment)

    const sourceId = `${this.id}-segment-${segmentIndex}`
    const layerId = `${this.id}-segment-layer-${segmentIndex}`
    const caseLayerId = `${this.id}-segment-case-layer-${segmentIndex}`

    this.map.removeSource(sourceId)

    // lineMetrics: true is required for line-gradient
    this.map.addSource(sourceId, {
      type: 'geojson',
      lineMetrics: true,
      data: {
        type: 'Feature',
        properties: {},
        geometry: {
          type: 'LineString',
          coordinates: geometry.map(c => [c.lng, c.lat]),
        },
      },
    })
    this.sources.add(sourceId)

    // Build cumulative distances for the geometry
    const cumDist: number[] = [0]
    for (let i = 1; i < geometry.length; i++) {
      const prev = geometry[i - 1]
      const curr = geometry[i]
      const d = haversineMeters(prev.lat, prev.lng, curr.lat, curr.lng)
      cumDist.push(cumDist[i - 1] + d)
    }
    const totalDist = cumDist[cumDist.length - 1]

    // Build step expression: ['step', ['line-progress'], defaultColor, frac1, color1, frac2, color2, ...]
    // line-progress ranges from 0 to 1 along the line
    const mainStops = routeGradientStops(edgeSegments, totalDist, profile, defaultColor, false)
    const caseStops = routeGradientStops(edgeSegments, totalDist, profile, defaultCaseColor, true)

    // Case layer (border) — line-gradient cannot combine with line-dasharray
    this.addLayer({
      id: caseLayerId,
      groupId: this.id,
      name: `Trip ${this.trip.id} Segment ${segmentIndex} Case`,
      type: LayerType.CUSTOM,
      showInLayerSelector: false,
      visible: true,
      engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
      order: 0,
      configuration: {
        id: caseLayerId,
        type: 'line',
        source: sourceId,
        slot: 'route',
        metadata: ROUTE_BAND,
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: {
          'line-gradient': caseStops,
          'line-width': 8,
          'line-opacity': 1.0,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any,
    })

    // Main layer
    this.addLayer({
      id: layerId,
      groupId: this.id,
      name: `Trip ${this.trip.id} Segment ${segmentIndex}`,
      type: LayerType.CUSTOM,
      showInLayerSelector: false,
      visible: true,
      engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
      order: 1,
      configuration: {
        id: layerId,
        type: 'line',
        source: sourceId,
        slot: 'route',
        metadata: ROUTE_BAND,
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: {
          'line-gradient': mainStops,
          'line-width': 6,
          'line-opacity': 1.0,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any,
    })
  }

  private _addConnectorLayer(
    currentSegment: TripSegment,
    nextSegment: TripSegment,
    segmentIndex: number,
  ): void {
    if (!currentSegment.geometry || !nextSegment.geometry) return
    if (!Array.isArray(currentSegment.geometry) || !Array.isArray(nextSegment.geometry)) return

    const lastPoint =
      currentSegment.geometry[currentSegment.geometry.length - 1]
    const nextPoint = nextSegment.geometry[0]

    // Guard: both endpoints must exist and have valid coordinates
    if (!lastPoint?.lng || !lastPoint?.lat || !nextPoint?.lng || !nextPoint?.lat) return
    const sourceId = `${this.id}-connector-${segmentIndex}`
    const layerId = `${this.id}-connector-layer-${segmentIndex}`
    const caseLayerId = `${this.id}-connector-case-layer-${segmentIndex}`

    // Ensure source doesn't already exist
    this.map.removeSource(sourceId)

    this.map.addSource(sourceId, {
      type: 'geojson',
      data: {
        type: 'Feature',
        properties: {},
        geometry: {
          type: 'LineString',
          coordinates: [
            [lastPoint.lng, lastPoint.lat],
            [nextPoint.lng, nextPoint.lat],
          ],
        },
      },
    })

    // Track the source for cleanup
    this.sources.add(sourceId)

    // Add the case layer (border) first
    this.addLayer({
      id: caseLayerId,
      groupId: this.id,
      name: `Trip ${this.trip.id} Connector ${segmentIndex} Case`,
      type: LayerType.CUSTOM,
      showInLayerSelector: true,
      visible: true,
      engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
      order: 0, // Add order property
      configuration: {
        id: caseLayerId,
        type: 'line',
        source: sourceId,
        slot: 'route',
        metadata: ROUTE_BAND,
        layout: {
          'line-join': 'round',
          'line-cap': 'round',
        },
        paint: {
          'line-color': palette.parchment[700],
          'line-width': 6,
          'line-dasharray': [1, 2],
          'line-opacity': 1.0,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any,
    })

    // Add the main layer on top
    this.addLayer({
      id: layerId,
      groupId: this.id,
      name: `Trip ${this.trip.id} Connector ${segmentIndex}`,
      type: LayerType.CUSTOM,
      showInLayerSelector: true,
      visible: true,
      engine: [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
      order: 1, // Add order property
      configuration: {
        id: layerId,
        type: 'line',
        source: sourceId,
        slot: 'route',
        metadata: ROUTE_BAND,
        layout: {
          'line-join': 'round',
          'line-cap': 'round',
        },
        paint: {
          'line-color': palette.parchment[500],
          'line-width': 4,
          'line-dasharray': [1, 2],
          'line-opacity': 1.0,
          'line-emissive-strength': 1,
          'line-occlusion-opacity': 0.5,
        },
      } as any,
    })
  }

  /**
   * Enhanced destroy method for trip groups
   */
  destroy(): void {
    // Remove all layers first
    for (const layerId of this.layers.keys()) {
      try {
        this.map.removeLayer(layerId)
      } catch (e) {
        console.warn(`Failed to remove layer ${layerId}:`, e)
      }
    }
    this.layers.clear()

    // Remove all sources
    for (const sourceId of this.sources) {
      try {
        this.map.removeSource(sourceId)
      } catch (e) {
        console.warn(`Failed to remove source ${sourceId}:`, e)
      }
    }
    this.sources.clear()
  }
}
