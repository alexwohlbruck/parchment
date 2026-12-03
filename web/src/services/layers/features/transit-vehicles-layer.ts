/**
 * Transit Vehicles Marker Layer
 *
 * Renders live GTFS-RT vehicle positions as animated markers on the
 * map.  Uses a distance-space interpolation model informed by
 * industry practice (OneBusAway, Google Maps patent 12163792):
 *
 *   1. Snap each GPS fix to the route polyline → distance in meters
 *   2. Smooth the speed across fixes, preferring a TripUpdate arrival
 *   3. Scale coasting by how consistently the last three fixes agree
 *   4. Glide forward to a fix ahead; hold for one behind, never reverse
 *
 * Free-space fallback (no shape loaded yet) uses lat/lng lerp +
 * bearing-based projection with the same blend pattern.
 */

import { computed, watch, type WatchStopHandle } from 'vue'
import {
  BaseMarkerLayer,
  type MapMarkerAPI,
  type MarkerData,
} from '@/services/layers/markers/base-marker-layer'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useTransitVehiclesStore } from '@/stores/transit/transit-vehicles.store'
import { useTransitFocusStore } from '@/stores/transit/transit-focus.store'
import { buildPolylineDistances } from '@/lib/map/motion/constrained-track'
import { pushFix } from '@/lib/transit/vehicle-motion'
import {
  buildConstrainedTrack,
  buildFreeTrack,
  predictTransit,
  sampleFix,
  type SampleRow,
  type ShapeCache,
  type TransitTrack,
} from '@/lib/transit/vehicle-tracks'
import { fetchRouteShape } from '@/services/transit/transit-shapes.service'
import type { LngLat } from '@/types/map.types'
import {
  register as registerTick,
  requestTick,
  type Tick,
} from '@/lib/map/motion/animation-scheduler'
import TransitVehicleMarker from '@/components/map/markers/TransitVehicleMarker.vue'
import type { TransitVehiclePosition } from '@/types/trip.types'
import { distanceMeters } from '@/lib/geo/geodesy'

// ── Constants ─────────────────────────────────────────────────────

const POSITION_EPSILON_DEG = 0.0000005

/** Max cached shapes (LRU eviction by insertion order). */
const MAX_SHAPE_CACHE = 100

// ── Shape cache ──────────────────────────────────────────────────

const pendingShapeFetches = new Set<string>()

// ── Layer ─────────────────────────────────────────────────────────

export class TransitVehiclesLayer extends BaseMarkerLayer {
  private layersStore = useLayersStore()
  private transitVehiclesStore = useTransitVehiclesStore()
  private transitFocusStore = useTransitFocusStore()

  private tracks = new Map<string, TransitTrack>()
  private lastRendered = new Map<string, { lat: number; lng: number }>()
  private unregisterTick: (() => void) | null = null
  private samplesWatchStop: WatchStopHandle | null = null
  private pollingWatchStop: WatchStopHandle | null = null
  private currentMarkerSnapshots = new Map<string, string>()

  private shapeCache = new Map<string, ShapeCache>()

  private getBoundsFn: (() => {
    north: number
    south: number
    east: number
    west: number
  } | null) | null = null

  constructor() {
    const layersStore = useLayersStore()
    const transitFocusStore = useTransitFocusStore()
    const isEnabled = computed(() => {
      // Enable whenever a route or an itinerary is the map's subject
      if (transitFocusStore.isActive) return true
      // Or when the legacy layer toggle is on
      const layer = layersStore.layers.find(
        (l) => l.configuration?.id === 'transit-vehicles',
      )
      if (!layer) return false
      if (layer.visible) return true
      if (layer.groupId) {
        const group = layersStore.allLayerGroups?.find(
          (g: any) => g.id === layer.groupId,
        )
        if (group?.visible) return true
      }
      return false
    })

    super({
      idPrefix: 'transit-vehicle-',
      component: TransitVehicleMarker,
      enabled: isEnabled,
      zIndex: 1,
    })
  }

  initialize(mapAPI: MapMarkerAPI) {
    super.initialize(mapAPI)
    this.startSampleWatcher()
    this.unregisterTick = registerTick(this.tick)
  }

  setGetBounds(
    fn: () => {
      north: number
      south: number
      east: number
      west: number
    } | null,
  ) {
    this.getBoundsFn = fn
    this.setupPollingWatcher()
  }

  protected getData(): MarkerData[] {
    const focus = this.transitFocusStore
    // A focused route or itinerary supplies its own vehicles, already
    // scoped to the lines it rides; otherwise the viewport feed answers.
    const visible = focus.visibleVehicleIds
    const vehicleEntries: TransitVehiclePosition[] = focus.isActive
      ? Array.from(focus.vehicles.values()).filter(v => visible.has(v.vehicleId))
      : Array.from(this.transitVehiclesStore.vehicles.values())

    // Empty emphasis means nothing on screen can be called the rider's, and
    // so nothing fades: every train at full strength beats the wrong one lit.
    const emphasized = focus.emphasizedVehicleIds
    const hasEmphasis = emphasized.size > 0

    // The focused view's own data is the authority on a line's mode; the
    // vehicle feed's enrichment cache can be stale about it.
    const routeTypeOverride = focus.routeTypeOverride

    return vehicleEntries.map((v: TransitVehiclePosition) => ({
      id: v.vehicleId,
      lngLat: { lat: v.position.lat, lng: v.position.lng },
      props: {
        vehicleId: v.vehicleId,
        routeShortName: v.routeShortName,
        routeColor: v.routeColor,
        routeTextColor: v.routeTextColor,
        routeType: routeTypeOverride ?? v.routeType,
        bearing: v.bearing,
        timestamp: v.timestamp,
        selected: emphasized.has(v.vehicleId),
        dimmed: hasEmphasis && !emphasized.has(v.vehicleId),
        onSelect: (id: string) => focus.selectVehicle(id),
      },
    }))
  }

  // ── WebSocket subscription lifecycle ──────────────────────────────

  private setupPollingWatcher() {
    this.pollingWatchStop?.()

    if (!this.enabled || !this.getBoundsFn) return

    const getBounds = this.getBoundsFn

    this.pollingWatchStop = watch(
      this.enabled,
      (visible) => {
        if (visible && !this.transitFocusStore.isActive) {
          // Only subscribe to the global WS feed when nothing is focused.
          // A focused route or trip does its own HTTP polling.
          this.transitVehiclesStore.subscribe(getBounds)
        } else if (!visible) {
          this.transitVehiclesStore.unsubscribe()
          this.tracks.clear()
          this.lastRendered.clear()
          this.currentMarkerSnapshots.clear()
        }
      },
      { immediate: true },
    )
  }

  // ── Shape caching ────────────────────────────────────────────────

  private shapeKey(feedId: string, routeId: string): string {
    return `${feedId}:${routeId}`
  }

  private fetchShapeIfNeeded(feedId: string, routeId: string) {
    const key = this.shapeKey(feedId, routeId)
    if (this.shapeCache.has(key) || pendingShapeFetches.has(key)) return
    pendingShapeFetches.add(key)

    fetchRouteShape(feedId, routeId)
      .then((coordinates) => {
        if (!coordinates.length) return
        const polyline: LngLat[] = coordinates.map(([lng, lat]) => ({
          lat,
          lng,
        }))
        const distances = buildPolylineDistances(polyline)
        if (this.shapeCache.size >= MAX_SHAPE_CACHE) {
          const first = this.shapeCache.keys().next().value
          if (first) this.shapeCache.delete(first)
        }
        this.shapeCache.set(key, { polyline, distances })
        requestTick()
      })
      .catch(() => {})
      .finally(() => {
        pendingShapeFetches.delete(key)
      })
  }

  // ── Sample watcher ─────────────────────────────────────────────

  private startSampleWatcher() {
    this.samplesWatchStop = watch(
      () => {
        // Read from whichever store is providing vehicle data
        const source = this.transitFocusStore.isActive
          ? this.transitFocusStore.vehicles
          : this.transitVehiclesStore.vehicles

        return Array.from(source.values()).map(
          (v) => ({
            id: v.vehicleId,
            lat: v.position.lat,
            lng: v.position.lng,
            timestamp: new Date(v.timestamp).getTime(),
            speed: v.speed ?? null,
            heading: v.bearing ?? null,
            feedId: v.feedId,
            routeId: v.routeId,
            routeType: v.routeType ?? null,
            nextStopId: v.nextStopId ?? null,
            nextStopArrival: v.nextStopArrival
              ? new Date(v.nextStopArrival).getTime()
              : null,
            // Previous position from the prior GTFS-RT snapshot —
            // allows instant interpolation on first fetch.
            previousLat: v.previousPosition?.lat ?? null,
            previousLng: v.previousPosition?.lng ?? null,
            previousTimestamp: v.previousTimestamp
              ? new Date(v.previousTimestamp).getTime()
              : null,
          }),
        )
      },
      (rows) => {
        const now = Date.now()
        const seen = new Set<string>()

        for (const row of rows) {
          seen.add(row.id)
          let existing = this.tracks.get(row.id)

          if (existing && existing.lastSampleTimestamp === row.timestamp) continue

          const lastFix = existing?.fixes[existing.fixes.length - 1]
          if (existing && lastFix && distanceMeters(lastFix.lngLat, { lat: row.lat, lng: row.lng }) < 2) {
            // A vehicle reporting the same spot again has stopped; stop coasting.
            existing.lastSampleTimestamp = row.timestamp
            existing.fixes = pushFix(existing.fixes, sampleFix(row))
            existing.drConfidence = 0
            continue
          }

          // Hoist shape lookup — used by both bootstrap and normal path.
          const shapeKey =
            row.feedId && row.routeId
              ? this.shapeKey(row.feedId, row.routeId)
              : null
          const shape = shapeKey ? this.shapeCache.get(shapeKey) : null

          // Bootstrap: if this is the first time we see this vehicle and the
          // server provided a previousPosition, create a synthetic "prior"
          // track so the current sample becomes the second data point. This
          // gives us speed + direction immediately — no 5s wait for the next
          // poll to start interpolation.
          //
          // Staleness guard: reject previous positions older than 120s —
          // stale data produces near-zero speed and multi-minute transitions.
          const MAX_BOOTSTRAP_AGE_MS = 120_000
          if (
            !existing &&
            row.previousLat != null && row.previousLng != null && row.previousTimestamp != null &&
            (row.timestamp - row.previousTimestamp) < MAX_BOOTSTRAP_AGE_MS
          ) {
            const prevRow: SampleRow = {
              lat: row.previousLat,
              lng: row.previousLng,
              timestamp: row.previousTimestamp,
              speed: null,
              heading: null,
              routeType: row.routeType,
              nextStopId: null,
              nextStopArrival: null,
            }
            if (shape) {
              existing = buildConstrainedTrack(undefined, prevRow, shape, now, this.transitFocusStore.focusedStops)
            } else {
              existing = buildFreeTrack(undefined, prevRow, now)
            }
            // Don't set it on this.tracks yet — the current row will
            // immediately overwrite it below using this as `existing`.
          }

          if (shape) {
            this.tracks.set(
              row.id,
              buildConstrainedTrack(existing, row, shape, now, this.transitFocusStore.focusedStops),
            )
          } else {
            this.tracks.set(
              row.id,
              buildFreeTrack(existing, row, now),
            )
            if (row.feedId && row.routeId) {
              this.fetchShapeIfNeeded(row.feedId, row.routeId)
            }
          }
        }

        for (const id of Array.from(this.tracks.keys())) {
          if (!seen.has(id)) {
            this.tracks.delete(id)
            this.lastRendered.delete(id)
          }
        }

        if (rows.length > 0) requestTick()
      },
      { immediate: true },
    )
  }

  // ── Marker reconciliation ──────────────────────────────────────

  protected updateMarkers(data: MarkerData[]) {
    if (!this.mapAPI) return
    if (this.enabled && !this.enabled.value) return

    const newMarkerIds = new Set<string>()

    for (const markerData of data) {
      const fullId = `${this.idPrefix}${markerData.id}`
      newMarkerIds.add(fullId)

      const snapshot = this.snapshotProps(markerData)
      const previous = this.currentMarkerSnapshots.get(fullId)

      if (this.mapAPI.hasMarker(fullId) && previous === snapshot) {
        continue
      }

      if (this.mapAPI.hasMarker(fullId)) {
        this.mapAPI.removeMarker(fullId)
      }
      const lastPos = this.lastRendered.get(markerData.id)
      const createPos = lastPos
        ? { lat: lastPos.lat, lng: lastPos.lng }
        : markerData.lngLat

      this.mapAPI.addVueMarker(
        fullId,
        createPos,
        this.component,
        markerData.props,
        this.zIndex,
        markerData.dragOptions,
      )
      this.currentMarkerSnapshots.set(fullId, snapshot)
    }

    for (const oldId of this.currentMarkerIds) {
      if (!newMarkerIds.has(oldId)) {
        this.mapAPI.removeMarker(oldId)
        this.currentMarkerSnapshots.delete(oldId)
      }
    }
    this.currentMarkerIds = newMarkerIds
    if (data.length > 0) requestTick()
  }

  private snapshotProps(markerData: MarkerData): string {
    const p = markerData.props as {
      routeColor?: string
      routeShortName?: string
      routeType?: string
      timestamp?: string
      selected?: boolean
      dimmed?: boolean
    }
    return [
      p.routeColor ?? '',
      p.routeShortName ?? '',
      p.routeType ?? '',
      p.selected ? 's' : '',
      p.dimmed ? 'd' : '',
      p.timestamp
        ? Math.floor(new Date(p.timestamp).getTime() / 60_000)
        : 'na',
    ].join('|')
  }

  // ── Per-frame animation tick ────────────────────────────────────

  private tick: Tick = (_rafTime) => {
    if (!this.mapAPI) return 'done'
    if (this.enabled && !this.enabled.value) return 'done'
    if (this.tracks.size === 0) return 'done'

    const now = Date.now()

    let anyMoved = false
    for (const [id, track] of this.tracks) {
      const fullId = `${this.idPrefix}${id}`
      if (!this.mapAPI.hasMarker(fullId)) continue
      const pos = predictTransit(track, now)
      const prev = this.lastRendered.get(id)
      if (
        prev &&
        Math.abs(pos.lat - prev.lat) < POSITION_EPSILON_DEG &&
        Math.abs(pos.lng - prev.lng) < POSITION_EPSILON_DEG
      ) {
        continue
      }
      this.mapAPI.setMarkerLngLat(fullId, pos)
      this.lastRendered.set(id, { lat: pos.lat, lng: pos.lng })
      anyMoved = true
    }
    return anyMoved ? 'active' : 'idle'
  }

  // ── Cleanup ─────────────────────────────────────────────────────

  destroy() {
    this.pollingWatchStop?.()
    this.pollingWatchStop = null
    this.unregisterTick?.()
    this.unregisterTick = null
    this.samplesWatchStop?.()
    this.samplesWatchStop = null
    this.transitVehiclesStore.unsubscribe()
    this.tracks.clear()
    this.lastRendered.clear()
    this.currentMarkerSnapshots.clear()
    this.shapeCache.clear()
    pendingShapeFetches.clear()
    this.getBoundsFn = null
    super.destroy()
  }
}
