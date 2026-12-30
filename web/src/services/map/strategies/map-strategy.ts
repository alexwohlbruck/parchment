import type { GuidanceRoute, GuidanceVehicle } from '@/services/guidance/guidance-map.types'
import type { NavRoute } from '@/lib/guidance/nav-route'
import type { FitBoundsOptions, MapCamera, MapEvents } from '@/types/map.types'
import type { FloorRequest } from '@/lib/indoor/indoor-venue'
import type { MapRenderBudget } from '@/lib/power/power-saver'
import type { ImagerySource } from '@/lib/imagery/imagery-stack'
import { type CameraOptions } from 'maplibre-gl'
import { SELECTED_MARKER_COLOR } from '@/lib/map-marker'
import {
  TERRAIN_SOURCE_ID,
  TERRAIN_EXAGGERATION,
  terrainSource,
} from '@/lib/map-style/terrain'
import { MapLayerGroup } from '@/services/map/strategies/layer-group'
import { TripGroup } from '@/services/map/strategies/trip-group'
import {
  Basemap,
  Layer,
  MapSettings,
  MapStyleId,
  MapProjection,
  MapTheme,
  MapColorTheme,
  Pegman,
  LngLat,
  ShadowMode,
} from '@/types/map.types'
import { TripsResponse } from '@/types/directions.types'
import { Component } from 'vue'
import {
  createVueMarkerElement,
  destroyVueMarkerElement,
} from '@/services/map/vue-marker'
import { mapEventBus } from '@/lib/event-bus'
import { hapticImpact } from '@/lib/platform/haptics'
import { liftPixels } from '@/lib/guidance/deck-lift'
import type { RouteTrack } from '@/lib/map-decks/deck.types'
import { metersPerPixel } from '@/lib/guidance/camera-framing'
import {
  mapPoiClickPolicy,
  PoiTapController,
  type PoiPointerEvent,
} from '@/lib/map/interaction/map-poi-interaction'

export class MapStrategy {
  mapInstance: any
  container: HTMLElement
  options: MapSettings
  accessToken?: string
  markers: Map<string, any> = new Map() // Track active markers
  layerGroups: Map<string, MapLayerGroup> = new Map()
  protected clickDebounceTimer: number | null = null
  private poiTapController: PoiTapController | null = null
  private cancelPendingDoubleTapZoom = (event: {
    originalEvent?: { type?: string; touches?: { length: number } }
  }) => {
    const touchEvent = event.originalEvent
    if (touchEvent?.type !== 'touchmove' || touchEvent.touches?.length !== 1) {
      return
    }

    const doubleClickZoom = this.mapInstance?.doubleClickZoom
    if (!doubleClickZoom?.isEnabled?.()) return

    doubleClickZoom.disable()
    doubleClickZoom.enable()
  }

  constructor(container, options: MapSettings, accessToken?: string) {
    this.container = container
    this.options = options
    this.accessToken = accessToken
  }

  protected camera(): MapCamera {
    return {
      center: this.mapInstance.getCenter(),
      zoom: this.mapInstance.getZoom(),
      bearing: this.mapInstance.getBearing(),
      pitch: this.mapInstance.getPitch(),
    }
  }

  /** Waits 50 ms so a POI tap can claim the click and cancel this one. */
  protected emitDebouncedClick(e: Pick<MapEvents['click'], 'lngLat' | 'point'>) {
    if (this.clickDebounceTimer) {
      clearTimeout(this.clickDebounceTimer)
    }

    this.clickDebounceTimer = window.setTimeout(() => {
      mapEventBus.emit('click', {
        lngLat: e.lngLat,
        point: e.point,
      })
      this.clickDebounceTimer = null
    }, 50)
  }

  protected async emitContextMenu(
    lngLat: { lng: number; lat: number },
    point: { x: number; y: number },
    pointerType: string | null,
  ) {
    hapticImpact('medium')
    mapEventBus.emit('contextmenu', { lngLat, point, pointerType })
  }

  /** Attach the shared single/double/drag tap recognizer after map creation. */
  protected setupPoiClickHandling() {
    this.poiTapController?.destroy()
    this.mapInstance.off?.('zoomstart', this.cancelPendingDoubleTapZoom)
    const element = this.mapInstance.getCanvasContainer?.()
      ?? this.mapInstance.getCanvas()
    this.poiTapController = new PoiTapController(element)
    this.mapInstance.on?.('zoomstart', this.cancelPendingDoubleTapZoom)
  }

  /**
   * Run a place-like map action through the shared policy and tap recognizer.
   * False leaves the generic map click available to a drawing/capture tool.
   */
  dispatchPoiClick(
    event: PoiPointerEvent,
    action: () => void,
    prefetch?: () => void,
  ) {
    if (!mapPoiClickPolicy.enabled) return false
    if (!this.poiTapController) {
      action()
      this.cancelPendingMapClick()
      return true
    }
    const accepted = this.poiTapController.handle(event, action, prefetch)
    if (accepted) this.cancelPendingMapClick()
    return accepted
  }

  protected destroyPoiClickHandling() {
    this.cancelPendingMapClick()
    this.mapInstance?.off?.('zoomstart', this.cancelPendingDoubleTapZoom)
    this.poiTapController?.destroy()
    this.poiTapController = null
  }

  private cancelPendingMapClick() {
    if (this.clickDebounceTimer) clearTimeout(this.clickDebounceTimer)
    this.clickDebounceTimer = null
  }

  setPegman(pegman: Pegman) {}
  setPoiLabels(value: boolean) {}
  setRoadLabels(value: boolean) {}
  setTransitLabels(value: boolean) {}

  /**
   * Hide the basemap's own transit POIs while a transit overlay draws its own.
   * MapLibre only — Mapbox Standard has no equivalent basemap layer to filter.
   */
  setBasemapTransitPoisVisible(_visible: boolean) {}
  setPlaceLabels(value: boolean) {}

  /**
   * Show or hide a named group of the basemap's own layers, for an overlay
   * group whose cartography the basemap has to draw; see `basemapGroup` on
   * `DefaultLayerGroupTemplate`. A no-op on an engine whose basemap is not
   * ours to address.
   */
  setBasemapGroup(name: string, value: boolean) {}
  setMapProjection(projection: MapProjection) {}

  /**
   * Whether a sphere is on screen — not the same question as whether the globe
   * projection is selected. Both engines ease the globe into Mercator as you
   * zoom in, at zooms of their own, so a globe map is a flat map everywhere a
   * street is legible.
   *
   * Anything that only makes sense against a flat map asks this. False here
   * because a strategy with no globe never draws one.
   */
  isGlobeRendering(): boolean {
    return false
  }

  /**
   * Whether the sphere reads as an OBJECT — a disc with an edge and an
   * obvious centre — rather than merely being drawn by the globe render
   * path. The two part ways on MapLibre, which keeps easing the globe into
   * Mercator until street zooms: at z8 its render path is still spherical,
   * but the screen shows what anyone would call a flat map.
   *
   * Padding asks this one. Moving the focal point off-centre is invisible on
   * a map that covers the canvas, and glaring on a disc — so padding is
   * dropped only while a disc is what the rider sees. Keying it on the
   * render path instead made MapLibre's padding snap on and off at z12,
   * shifting the map sideways on an ordinary city zoom.
   */
  isSphereVisible(): boolean {
    return this.isGlobeRendering()
  }
  /**
   * Draw the top-down view orthographically rather than in perspective, so a
   * flat-on view has no vanishing point: building walls stop splaying outward
   * from the middle of the screen and a roof sits over its own footprint.
   * Perspective comes back once the camera is tilted.
   *
   * Each strategy subscribes to whatever it actually needs, because the two
   * engines need different upkeep: Mapbox has a real orthographic camera and
   * switches on pitch itself, but exposes it as a style property that a style
   * swap resets — so it re-applies on style load only. MapLibre 4 has no
   * orthographic camera and approximates one by narrowing the field of view,
   * which it has to undo when the map is tilted — so it also tracks pitch.
   */
  updateCameraProjection() {}
  /** Extrude the basemap's buildings. */
  setMap3dBuildings(value: boolean) {}
  /**
   * Draw the scene's repeated objects (trees, and later street furniture) as
   * models rather than as the flat marks that stand in for them. MapLibre only;
   * Mapbox Standard draws its own and has no hook for ours.
   */
  setMap3dObjects(value: boolean) {}
  /** Which views the building lighting casts shadows in. MapLibre only. */
  setShadowMode(mode: ShadowMode) {}
  /** The day of the year the 3D plants show, 0-364, or null for today. MapLibre only. */
  setPlantDay(day: number | null) {}
  /** Whether plants, grass and woods change through the year. MapLibre only. */
  setSeasons(value: boolean) {}
  /** Whether the slopes of hills are shaded. Ressel only. */
  setHillshade(value: boolean) {}
  /** Whether the light follows the map's time. Ressel only. */
  setSunByTime(value: boolean) {}
  setMapTheme(theme: MapTheme) {}
  setMapColorTheme(theme: MapColorTheme) {}
  setBasemap(basemap: Basemap) {}
  /** The sources satellite and hybrid draw, top first. Not on Mapbox. */
  setSatelliteImagery(stack: readonly ImagerySource[]) {}
  setMapStyle(styleId: MapStyleId) {}
  setHdRoads(value: boolean) {}
  /** Extreme battery saver's black, roads-only basemap. MapLibre only. */
  setRoadsOnly(value: boolean) {}
  /** Battery saver's cap on pixel density and frame rate. MapLibre only. */
  setRenderBudget(budget: MapRenderBudget) {}
  setIndoorMaps(value: boolean) {}
  /** Show another floor of the venue in focus. MapLibre and Ressel only; Mapbox brings its own picker. */
  setIndoorLevel(level: number | null) {}
  /** Show a guided step's floor until the rider picks another. MapLibre and Ressel only. */
  requestIndoorLevel(request: FloorRequest | null) {}
  setMapLanguage(locale: string): boolean {
    return false // Default: no reinitialization needed
  }
  addSource(sourceId: string, source: any) {}
  /**
   * Replace a live GeoJSON source's data without touching the layers drawn
   * from it — the cheap path for content that changes while you work.
   */
  addLayer(layer: Layer, overwrite: boolean = false) {}
  /** Repaint a layer `addLayer` drew, from a newer version of it. MapLibre and Ressel only. */
  restyleLayer(layer: Layer) {}
  removeLayer(layerId: Layer['configuration']['id']) {}
  toggleLayerVisibility(
    layerId: Layer['configuration']['id'],
    state?: boolean,
  ) {}
  destroy() {}
  locate() {}

  getBounds(): {
    north: number
    south: number
    east: number
    west: number
  } | null {
    const bounds = this.mapInstance?.getBounds()
    if (!bounds) return null
    return {
      north: bounds.getNorth(),
      south: bounds.getSouth(),
      east: bounds.getEast(),
      west: bounds.getWest(),
    }
  }

  /** Colour of the pin `addMarker` drops. */
  selectedMarkerColor(): string {
    return SELECTED_MARKER_COLOR
  }

  addMarker(id: string, lngLat: LngLat) {}

  addVueMarker(
    id: string,
    lngLat: LngLat,
    component: Component,
    props: Record<string, any> = {},
    zIndex?: number,
    dragOptions?: {
      onDragEnd: (lngLat: LngLat) => void
      onDrag?: (lngLat: LngLat) => void
    },
  ) {
    this.removeMarker(id)

    const element = createVueMarkerElement(component, props)
    const draggable = !!dragOptions

    const marker = this.createMarker(element, draggable)
      .setLngLat(lngLat)
      .addTo(this.mapInstance)

    if (zIndex !== undefined) {
      const markerElement = marker.getElement()
      if (markerElement) {
        markerElement.style.zIndex = String(zIndex)
      }
    }

    if (draggable && dragOptions) {
      const el = marker.getElement()
      if (el) {
        el.style.cursor = 'move'
      }
      if (dragOptions.onDrag) {
        marker.on('drag', () => {
          const pos = marker.getLngLat()
          dragOptions.onDrag!({ lng: pos.lng, lat: pos.lat })
        })
      }
      marker.on('dragend', () => {
        const pos = marker.getLngLat()
        dragOptions.onDragEnd({ lng: pos.lng, lat: pos.lat })
      })
    }

    this.markers.set(id, marker)
  }

  /** The engine's own marker around an element; each strategy supplies its class. */
  protected createMarker(_element: HTMLElement, _draggable: boolean): any {
    throw new Error('createMarker is not implemented')
  }

  removeMarker(id: string) {
    const marker = this.markers.get(id)
    if (marker) {
      if (marker.getElement) {
        const element = marker.getElement()
        destroyVueMarkerElement(element)
      }
      marker.remove()
      this.markers.delete(id)
    }
  }

  /** Update an existing marker's position without removing it (e.g. during drag of another marker). */
  /** Draws a mounted marker this many metres above the ground, as on a bridge deck. */
  setMarkerLift(id: string, metres: number) {
    const marker = this.markers.get(id)
    if (!marker?.setOffset) return
    const lat = marker.getLngLat?.().lat ?? 0
    const px = liftPixels(metres, metersPerPixel(this.mapInstance.getZoom(), lat), this.mapInstance.getPitch())
    marker.setOffset([0, -px])
  }

  metersPerPixel(lat: number): number {
    return this.mapInstance ? metersPerPixel(this.mapInstance.getZoom(), lat) : 0
  }

  /** A 3D bridge deck's height under a point, in terrain metres, or null where there is none. */
  deckHeight(_lng: number, _lat: number, _along?: [number, number]): number | null {
    return null
  }

  /** The terrain's height at a point, or null without terrain. */
  groundHeight(_lng: number, _lat: number): number | null {
    return null
  }

  /** Runs whenever the drawn decks change; returns an unsubscribe. */
  onDecksChanged(_listener: () => void): () => void {
    return () => {}
  }

  /** Raises the camera's centre this far above the ground, as over a bridge deck; 0 rests it on the ground. */
  liftCenter(_metres: number) {}

  /** Spaces the map's own redraws, such as label fades, at least this far apart while a camera paces itself; 0 lifts it. */
  paceFrames(_ms: number) {}

  /** Places labels at most once per `ms` while a camera drives the view every frame; null lifts it. */
  paceLabels(_ms: number | null) {}

  /** Colours routes lifted onto bridge decks, or restores the default with null. */
  setDeckRouteColors(_colors: { route: string; casing: string } | null) {}

  /** Lays the navigated route over bridge decks as its track says, and tells it where; null stops. */
  trackDeckRoute(_track: RouteTrack | null) {}

  /** The navigated route as this engine draws it itself; null where style layers do. */
  guidanceRoute(_route: NavRoute): GuidanceRoute | null {
    return null
  }

  /** A vehicle this engine draws itself; null where a style layer does. */
  guidanceVehicle(): GuidanceVehicle | null {
    return null
  }

  /** Hides points of interest and stations while navigating; false where that is done layer by layer. */
  muteForGuidance(_muted: boolean): boolean {
    return false
  }

  /** Metres of the measured route already travelled. */
  setDeckRouteTravelled(_metres: number) {}

  setMarkerLngLat(id: string, lngLat: LngLat) {
    const marker = this.markers.get(id)
    if (marker && typeof marker.setLngLat === 'function') {
      marker.setLngLat(lngLat)
    }
  }

  /**
   * Rotate an existing marker to a compass heading without recreating it, and
   * toggle the `--heading-opacity` cue its element uses to show/hide the beam.
   * The marker is switched to `rotationAlignment: 'map'` so the heading stays
   * north-relative as the map rotates. Pitch defaults to viewport-flat so the
   * dot doesn't distort when tilted; the navigation arrow lies on the map.
   * `null` hides the beam.
   */
  setMarkerHeading(
    id: string,
    heading: number | null,
    spread = 1,
    pitchAlignment: 'map' | 'viewport' = 'viewport',
  ) {
    const marker = this.markers.get(id)
    if (!marker || typeof marker.setRotation !== 'function') return

    const element = marker.getElement?.()

    if (heading === null || Number.isNaN(heading)) {
      element?.style.setProperty('--heading-opacity', '0')
      return
    }

    if (typeof marker.setRotationAlignment === 'function') {
      marker.setRotationAlignment('map')
    }
    if (typeof marker.setPitchAlignment === 'function') {
      marker.setPitchAlignment(pitchAlignment)
    }
    marker.setRotation(heading)
    element?.style.setProperty('--beam-spread', String(spread))
    element?.style.setProperty('--heading-opacity', '1')
  }

  hasMarker(id: string): boolean {
    return this.markers.has(id)
  }

  removeMarkersByPrefix(prefix: string) {
    const markerIds = Array.from(this.markers.keys()).filter(id =>
      id.startsWith(prefix)
    )
    markerIds.forEach(id => this.removeMarker(id))
  }

  // Trip visualization methods
  fitBounds(
    bounds: { minLat: number; minLng: number; maxLat: number; maxLng: number },
    options: FitBoundsOptions = {},
  ) {
    // A plain array, since either engine rejects the other's LngLatBounds.
    const lngLatBounds: [[number, number], [number, number]] = [
      [bounds.minLng, bounds.minLat],
      [bounds.maxLng, bounds.maxLat],
    ]

    this.mapInstance.fitBounds(lngLatBounds, {
      padding: options.padding || 100,
      duration: options.duration || 1000,
      easing: options.easing || (t => t * (2 - t)),
      ...options,
    })
  }

  flyTo(camera: Partial<CameraOptions>) {
    this.mapInstance.flyTo(camera)
  }

  jumpTo(camera: Partial<CameraOptions>) {
    this.mapInstance.jumpTo(camera)
  }

  removePegman() {
    // Remove pegman layers if they exist
    if (this.mapInstance.getLayer('pegman-fov')) {
      this.mapInstance.removeLayer('pegman-fov')
    }
    if (this.mapInstance.getLayer('pegman-position')) {
      this.mapInstance.removeLayer('pegman-position')
    }
    if (this.mapInstance.getSource('pegman')) {
      this.mapInstance.removeSource('pegman')
    }
  }

  removeSource(sourceId: string) {
    if (this.mapInstance.getSource(sourceId)) {
      this.mapInstance.removeSource(sourceId)
    }
  }

  resetNorth() {
    this.mapInstance.easeTo({
      bearing: 0,
      pitch: 0,
    })
  }

  resize() {
    this.mapInstance.resize()
  }

  protected terrainSource() {
    return terrainSource()
  }

  protected terrainSpec(): Record<string, unknown> {
    return { source: TERRAIN_SOURCE_ID, exaggeration: TERRAIN_EXAGGERATION }
  }

  setMap3dTerrain(value: boolean) {
    const present = !!this.mapInstance.getSource(TERRAIN_SOURCE_ID)
    if (value) {
      if (!present) this.mapInstance.addSource(TERRAIN_SOURCE_ID, this.terrainSource() as any)
      const current = present && this.mapInstance.getTerrain?.()
      if (current?.source !== TERRAIN_SOURCE_ID || current.exaggeration !== TERRAIN_EXAGGERATION) {
        this.mapInstance.setTerrain(this.terrainSpec() as any)
      }
    } else if (present) {
      // Order matters: a source still referenced by the terrain cannot be
      // removed, so the terrain has to be cleared first.
      this.mapInstance.setTerrain(null)
      this.mapInstance.removeSource(TERRAIN_SOURCE_ID)
    }
  }

  setRouteProfile(profile: import('@/lib/directions/route-profile-colors').RouteProfileType | null) {
    for (const [groupId, group] of this.layerGroups.entries()) {
      if (groupId.startsWith('trip-') && group instanceof TripGroup) {
        group.setRouteProfile(profile)
      }
    }
  }

  setSegmentRouteProfile(
    tripId: string,
    segmentIndex: number,
    profile: import('@/lib/directions/route-profile-colors').RouteProfileType | null,
  ) {
    const group = this.layerGroups.get(`trip-${tripId}`)
    if (group instanceof TripGroup) {
      group.setSegmentRouteProfile(segmentIndex, profile)
    }
  }

  setSourceData(sourceId: string, data: any) {
    // Only a GeoJSON source can take data in place; anything else is a no-op.
    const source = this.mapInstance.getSource(sourceId) as
      | { setData?: (data: any) => void }
      | undefined
    source?.setData?.(data)
  }

  shownTripIds(): Set<string> {
    return new Set(
      [...this.layerGroups.keys()]
        .filter(k => k.startsWith('trip-'))
        .map(k => k.slice('trip-'.length)),
    )
  }

  /** Returns whether the shown trips changed. */
  setTrips(trips: TripsResponse, visibleTripIds: Set<string>): boolean {
    // Idempotent: if we already show exactly these trips, skip destroy+recreate
    const currentTripIds = this.shownTripIds()
    if (
      currentTripIds.size === visibleTripIds.size &&
      [...visibleTripIds].every(id => currentTripIds.has(id))
    ) {
      return false
    }

    for (const groupId of this.layerGroups.keys()) {
      if (groupId.startsWith('trip-')) {
        this.layerGroups.get(groupId)?.destroy()
        this.layerGroups.delete(groupId)
      }
    }

    trips.trips.forEach(trip => {
      if (visibleTripIds.has(trip.id)) {
        this.layerGroups.set(`trip-${trip.id}`, new TripGroup(this, trip))
      }
    })

    return true
  }

  unsetTrips() {
    for (const groupId of this.layerGroups.keys()) {
      if (groupId.startsWith('trip-')) {
        this.layerGroups.get(groupId)?.destroy()
        this.layerGroups.delete(groupId)
      }
    }
  }

  zoomIn() {
    this.mapInstance.zoomIn()
  }

  zoomOut() {
    this.mapInstance.zoomOut()
  }

}
