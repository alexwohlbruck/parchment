/**
 * Base Marker Layer
 * 
 * Abstract base class for reactive marker layers that automatically sync with store state.
 * Each marker layer watches a specific piece of state and updates markers on the map accordingly.
 */

import { watch, type Ref, type WatchStopHandle } from 'vue'
import type { Component } from 'vue'
import type { LngLat } from '@/types/map.types'

export interface MarkerLayerConfig {
  /** Unique prefix for marker IDs in this layer */
  idPrefix: string
  /** Vue component to render for each marker */
  component: Component
  /** Whether the layer is currently enabled */
  enabled?: Ref<boolean>
  /** Z-index for markers in this layer (higher = on top) */
  zIndex?: number
}

export interface MarkerDragOptions {
  onDragEnd: (lngLat: LngLat) => void
  onDrag?: (lngLat: LngLat) => void
}

export interface MarkerData {
  /** Unique identifier for this marker within the layer */
  id: string
  /** Geographic coordinates */
  lngLat: LngLat
  /** Props to pass to the Vue component */
  props: Record<string, any>
  /** Optional drag handlers. When provided, marker becomes draggable. */
  dragOptions?: MarkerDragOptions
}

export interface MapMarkerAPI {
  addVueMarker(
    id: string,
    lngLat: LngLat,
    component: Component,
    props: Record<string, any>,
    zIndex?: number,
    dragOptions?: MarkerDragOptions,
  ): void
  removeMarker(id: string): void
  hasMarker(id: string): boolean
  /**
   * Move an already-mounted marker without recreating its Vue component.
   * Wraps maplibre's `Marker.setLngLat()` — a direct CSS-transform
   * update, suitable for per-frame animation. Subclasses (e.g.
   * friend-locations dead-reckoning) call this from their own rAF loop.
   */
  setMarkerLngLat(id: string, lngLat: LngLat): void
  /**
   * Rotate an already-mounted marker to a compass heading (degrees clockwise
   * from north) without recreating it — used by the user-location beam. Pass
   * `null` to hide the heading cue. The marker is rotated in map space so the
   * heading stays north-relative as the map turns. `spread` is a horizontal
   * scale for the beam cone (wider = less certain heading); defaults to 1.
   */
  setMarkerHeading(
    id: string,
    heading: number | null,
    spread?: number,
    pitchAlignment?: 'map' | 'viewport',
  ): void
  /** Raise a mounted marker this many metres, as onto a bridge deck. */
  setMarkerLift?(id: string, metres: number): void
  /** Ground distance one screen pixel covers at this latitude and the current zoom. */
  metersPerPixel?(lat: number): number
}

/**
 * Base class for marker layers
 * Subclasses implement `getData()` to provide reactive marker data
 */
export abstract class BaseMarkerLayer {
  protected idPrefix: string
  protected component: Component
  protected enabled: Ref<boolean> | undefined
  protected zIndex: number | undefined
  protected mapAPI: MapMarkerAPI | null = null
  protected watchStops: WatchStopHandle[] = []
  protected currentMarkerIds = new Set<string>()

  constructor(config: MarkerLayerConfig) {
    this.idPrefix = config.idPrefix
    this.component = config.component
    this.enabled = config.enabled
    this.zIndex = config.zIndex
  }

  /**
   * Subclasses must implement this to provide reactive marker data
   */
  protected abstract getData(): MarkerData[]

  /**
   * Get the ID prefix for this layer
   */
  getIdPrefix(): string {
    return this.idPrefix
  }

  /**
   * Get the z-index for this layer's markers
   */
  getZIndex(): number | undefined {
    return this.zIndex
  }

  /**
   * Initialize the layer with map API
   */
  initialize(mapAPI: MapMarkerAPI) {
    this.mapAPI = mapAPI
    this.setupWatcher()
  }

  /**
   * Set up reactive watcher to sync markers with data
   */
  protected setupWatcher() {
    this.watchStops.push(
      watch(
        () => this.getData(),
        (newData) => {
          this.updateMarkers(newData)
        },
        { deep: true, immediate: true },
      ),
    )

    if (this.enabled) {
      this.watchStops.push(
        watch(
          this.enabled,
          (isEnabled) => {
            if (!isEnabled) {
              this.clear()
            } else {
              this.updateMarkers(this.getData())
            }
          },
        ),
      )
    }
  }

  /**
   * Update markers on the map to match current data
   */
  protected updateMarkers(data: MarkerData[]) {
    if (!this.mapAPI) return
    if (this.enabled && !this.enabled.value) return

    const newMarkerIds = new Set<string>()

    // Add or update markers
    data.forEach(markerData => {
      const fullId = `${this.idPrefix}${markerData.id}`
      newMarkerIds.add(fullId)

      // Remove existing marker if it exists (to force re-render with new props)
      if (this.mapAPI!.hasMarker(fullId)) {
        this.mapAPI!.removeMarker(fullId)
      }
      
      // Add marker with current props and layer's z-index
      this.mapAPI!.addVueMarker(
        fullId,
        markerData.lngLat,
        this.component,
        markerData.props,
        this.zIndex,
        markerData.dragOptions,
      )
    })

    // Remove markers that are no longer in the data
    for (const oldId of this.currentMarkerIds) {
      if (!newMarkerIds.has(oldId)) {
        this.mapAPI!.removeMarker(oldId)
      }
    }

    this.currentMarkerIds = newMarkerIds
  }

  /**
   * Clear all markers in this layer
   */
  clear() {
    if (!this.mapAPI) return

    for (const id of this.currentMarkerIds) {
      this.mapAPI.removeMarker(id)
    }
    this.currentMarkerIds.clear()
  }

  /**
   * Destroy the layer and clean up watchers
   */
  destroy() {
    this.watchStops.forEach(stop => stop())
    this.watchStops = []
    this.clear()
    this.mapAPI = null
  }
}
