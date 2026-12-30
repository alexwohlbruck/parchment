import type { FitBoundsOptions } from '@/types/map.types'
import {
  ENGINE_PROJECTIONS,
  MapCamera,
  MapEngine,
  MapProjection,
  MapTheme,
  MapColorTheme,
  type MapEvents,
  type MapBounds,
  type MarkerId,
  MarkerIds,
  type LngLat,
  LayerType,
  LocateFlySpeed,
  StartupLocation,
  ShadowMode,
} from '@/types/map.types'
import type { Place } from '@/types/place.types'
import { poiPartialPlace } from '@/lib/place/poi-place'
import type { FloorRequest } from '@/lib/indoor/indoor-venue'
import { captureMapSnapshot } from '@/lib/map/map-snapshot'
import { useMapStore } from '@/stores/map/map.store'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useLayersService } from '@/services/layers/layers.service'
import { usePlacePolygonLayerService } from '@/services/layers/features/place-polygon-layer.service'
import { useSearchResultsLayerService } from '@/services/layers/features/search-results-layer.service'
import { useMarkerLayersService } from '@/services/layers/markers/marker-layers.service'
import { useNotesLayerService } from '@/services/layers/features/notes-layer.service'
import { useBookmarksLayerService } from '@/services/layers/features/bookmarks-layer.service'
import { useCollectionMarkersLayerService } from '@/services/layers/features/collection-markers-layer.service'
import { useRecentPlacesLayerService } from '@/services/layers/features/recent-places-layer.service'
import { useEnvironmentDataService } from '@/services/layers/features/environment-data.service'
import { useTimelineLayerService } from '@/services/layers/features/timeline-layer.service'
import { usePortolanTransitService } from '@/services/layers/features/portolan/portolan-transit.service'
import { usePortolanTransitStore } from '@/stores/transit/portolan-transit.store'
import { useLayerAppearanceStore } from '@/stores/layers/layer-appearance.store'
import { useAppStore } from '@/stores/app.store'
import { createAnimationHold } from '@/lib/map/camera/animation-hold'
import { trackHeldPointers } from '@/lib/map/camera/held-pointers'
import {
  calculateCameraPadding,
  calculateFitPadding,
  areaKey,
  paddingShift,
  paddingStep,
  roundPadding,
  toContainerRect,
  withExtraPadding,
  type Padding,
} from '@/lib/map/camera/map-padding'
import {
  boundsOfPoints,
  isRotatedOrPitched as cameraRotatedOrPitched,
  locateMove,
  resolveMapEngine,
  zoomChanged,
} from '@/lib/map/camera/map-camera'
import { leadTrip } from '@/lib/directions/mode-estimates'
import { rotationSnapBearing, rotationSnapTargets } from '@/lib/map/camera/rotation-snap'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { boxFillsView, tripsBounds } from '@/lib/directions/trip-bounds'
import type { LatLngBounds } from '@/lib/geo/map-bounds'
import type { TripsResponse } from '@/types/directions.types'
import { useThemeStore } from '@/stores/theme.store'
import { usePowerStore } from '@/stores/power.store'
import { mapRenderBudget } from '@/lib/power/power-saver'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { IntegrationId } from '@/types/integrations.types'
import { createSharedComposable, tryOnScopeDispose } from '@vueuse/core'
import { storeToRefs } from 'pinia'
import type { MapboxStrategy } from '@/services/map/strategies/mapbox-strategy'
import type { ImmersiveStrategy } from '@/services/map/strategies/immersive-strategy'
import type { ResselStrategy } from '@/services/map/strategies/ressel-strategy'
import { loadRessel, resselOffered } from '@/lib/map/ressel/load-ressel'
import { useResselAccess } from '@/services/map/ressel-access'
import type { ResselModule } from '@/types/ressel.types'
import { MaplibreStrategy } from '@/services/map/strategies/maplibre-strategy'
import { mapEventBus } from '@/lib/event-bus'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { AppRoute } from '@/router/app-route'
import { useRouter } from 'vue-router'
import { ref, watch, computed, Component } from 'vue'
import { storedLocale, translate } from '@/lib/i18n'
import { toast } from '@/lib/toast'
import { useGeolocationService } from '@/services/device/geolocation.service'
import { useOrientationService } from '@/services/device/orientation.service'
import { useSearchStore } from '@/stores/search.store'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { api } from '@/lib/api'
import { useAuthService } from '@/services/auth/auth.service'
import { PermissionId } from '@/types/auth.types'
import { availableImagery, resolveImageryStack } from '@/lib/imagery/imagery-stack'

// Mapbox GL is most of the map's code by size, and only premium users who
// pick the Mapbox engine ever run it. It loads the first time that engine is
// asked for; MapLibre, the default (and the embed's only engine), never waits
// on it.
// The experimental ImmersiveMap and Ressel engines load the same way.
let mapboxStrategyClass: typeof MapboxStrategy | undefined
let immersiveStrategyClass: typeof ImmersiveStrategy | undefined
let ressel: { module: ResselModule; Strategy: typeof ResselStrategy } | undefined
/** Set when Ressel did not load or start, so the map falls back to MapLibre until it is chosen again. */
let resselFailed = false

/** Loads the engine's code if it isn't loaded yet; undefined when it is. */
function loadMapEngine(mapEngine: MapEngine, onFailure: () => void): Promise<void> | undefined {
  if (mapEngine === MapEngine.MAPBOX && !mapboxStrategyClass) {
    return import('@/services/map/strategies/mapbox-strategy').then(m => {
      mapboxStrategyClass = m.MapboxStrategy
    })
  }
  if (mapEngine === MapEngine.IMMERSIVE && !immersiveStrategyClass) {
    return import('@/services/map/strategies/immersive-strategy').then(m => {
      immersiveStrategyClass = m.ImmersiveStrategy
    })
  }
  if (mapEngine === MapEngine.RESSEL && !ressel) {
    return Promise.all([loadRessel(), import('@/services/map/strategies/ressel-strategy')]).then(
      ([module, { ResselStrategy: Strategy }]) => {
        ressel = { module, Strategy }
      },
      error => {
        if (!resselOffered.value) return // A server without the optional module uses MapLibre.
        console.error('[map] Ressel failed to load', error)
        onFailure()
      },
    )
  }
  return undefined
}

/** ImmersiveMap needs WebGPU, and is offered in development builds only while it lacks the app's overlays. */
const hasWebGpu = typeof navigator !== 'undefined' && 'gpu' in navigator

function mapService() {
  const mapStore = useMapStore()
  const layersStore = useLayersStore()
  const layersService = useLayersService()
  const placePolygonLayerService = usePlacePolygonLayerService()
  const searchResultsLayerService = useSearchResultsLayerService()
  const markerLayersService = useMarkerLayersService()
  const notesLayerService = useNotesLayerService()
  const bookmarksLayerService = useBookmarksLayerService()
  const collectionMarkersLayerService = useCollectionMarkersLayerService()
  const recentPlacesLayerService = useRecentPlacesLayerService()
  const environmentDataService = useEnvironmentDataService()
  const timelineLayerService = useTimelineLayerService()
  const portolanTransitService = usePortolanTransitService()
  const appStore = useAppStore()
  const directionsStore = useDirectionsStore()
  const integrationsStore = useIntegrationsStore()
  const themeStore = useThemeStore()
  const authService = useAuthService()
  const photorealisticRefused = ref(false)
  const imageryStack = computed(() =>
    resolveImageryStack(
      mapStore.settings.satelliteImagery ?? [],
      availableImagery(
        layersStore.layers,
        authService.hasPermission(PermissionId.PREMIUM_PHOTOREALISTIC_3D) && !photorealisticRefused.value,
      ),
    ),
  )
  const { layers } = storeToRefs(layersStore)
  const { accentColor, isDark } = storeToRefs(themeStore)
  const router = useRouter()
  let mapStrategy: MapStrategy
  let mapContainer: HTMLElement

  const {
    isMapReady,
    isRotatedOrPitched,
    isCurrentlyRotating,
    isCurrentlyZooming,
  } = storeToRefs(mapStore)
  const queuedTrips = ref<{ trips: TripsResponse; visibleTripIds: Set<string> } | null>(
    null,
  )
  let isReinitializingForLanguage = false

  let rotatingHideTimeout: ReturnType<typeof setTimeout> | null = null
  let zoomingHideTimeout: ReturnType<typeof setTimeout> | null = null
  const CONTROL_HIDE_DELAY = 1500 // ms before hiding controls after interaction stops

  // Watch for theme changes to update polygon colors and basemap fade
  watch([accentColor, isDark], () => {
    if (mapStrategy && isMapReady.value) {
      placePolygonLayerService.updatePlacePolygonColors(mapStrategy)

      // Re-evaluate basemap fade when dark mode changes
      const fadeBasemapGroupIds = new Set(
        layersStore.allLayerGroups
          .filter(g => g.fadeBasemap && g.visible)
          .map(g => g.id),
      )
      const hasFadeBasemapLayers = layers.value.some(
        l => (l.fadeBasemap || (l.groupId && fadeBasemapGroupIds.has(l.groupId))) && l.visible,
      )
      if (hasFadeBasemapLayers) {
        const shouldUseFaded = !themeStore.isDark
        mapStrategy.setMapColorTheme(
          shouldUseFaded ? MapColorTheme.FADED : MapColorTheme.DEFAULT,
        )
      }
    }
  })

  function resselFailedToStart() {
    resselFailed = true
    ressel = undefined
    toast.error(translate('palette.commands.chooseMapEngine.arguments.engine.values.ressel.failed'), {
      id: 'ressel-start',
      force: true,
      action: {
        label: translate('general.retry'),
        onClick: () => {
          if (mapContainer?.isConnected && resselFailed) setMapEngine(MapEngine.RESSEL)
        },
      },
    })
  }

  function getMapStrategy(
    container: string | HTMLElement,
    mapEngine: MapEngine,
    accessToken?: string,
    language?: string,
  ) {
    const { settings, mapCamera } = mapStore

    const options = {
      ...settings,
      theme: isDark.value ? MapTheme.DARK : MapTheme.LIGHT,
      camera: mapCamera,
    }

    // Convert locale to language code (e.g., 'en-US' -> 'en')
    const languageCode = language ? language.split('-')[0] : undefined

    switch (mapEngine) {
      case MapEngine.MAPBOX:
        return new mapboxStrategyClass!(container, options, accessToken, languageCode)
      case MapEngine.IMMERSIVE:
        return new immersiveStrategyClass!(container as HTMLElement, options, languageCode)
      case MapEngine.RESSEL:
        return new ressel!.Strategy(container as HTMLElement, {
          module: ressel!.module,
          settings: options,
          imagery: imageryStack.value,
          tileRoot: `${api.defaults.baseURL}/proxy/barrelman`,
          language: languageCode,
          snapBearings: center =>
            rotationSnapTargets({
              center,
              northUpSnap: mapStore.settings.northUpSnap,
              gridSnapMode: mapStore.settings.gridSnapMode,
            }),
          onFailure: () => {
            resselFailedToStart()
            setMapEngine(MapEngine.MAPLIBRE, true)
          },
        })
      case MapEngine.MAPLIBRE: {
        // Route tile requests through the Parchment server's proxy to avoid
        // CORS issues with the Barrelman tile server.  The proxy handles
        // auth and caching headers.
        const proxyBaseUrl = `${api.defaults.baseURL}/proxy/barrelman`
        return new MaplibreStrategy(
          container,
          options,
          accessToken,
          proxyBaseUrl,
          imageryStack.value,
        )
      }
    }
  }

  function setMapContainer(container: HTMLElement) {
    mapContainer = container
  }

  function getMapEngineCredentials(mapEngine: MapEngine) {
    switch (mapEngine) {
      case MapEngine.MAPBOX:
        return integrationsStore.getIntegrationConfigValue(
          IntegrationId.MAPBOX,
          'accessToken',
        )
      case MapEngine.MAPLIBRE:
        // MapLibre doesn't need credentials, but could be extended for API keys
        return undefined
      default:
        return undefined
    }
  }

  const canUseMapboxEngine = computed(() =>
    authService.hasPermission(PermissionId.PREMIUM_LAYERS),
  )
  const canUseImmersiveEngine = computed(() =>
    hasWebGpu && authService.hasPermission(PermissionId.MAP_IMMERSIVE_ENGINE),
  )
  const canUseResselEngine = useResselAccess()

  /**
   * Resolve the effective engine, falling back to MapLibre when the user
   * may not use the one asked for or it failed to start.
   */
  function resolveEngine(requested: MapEngine): MapEngine {
    return resolveMapEngine(
      requested,
      canUseMapboxEngine.value,
      canUseImmersiveEngine.value,
      canUseResselEngine.value && !resselFailed,
    )
  }

  watch(canUseMapboxEngine, (canUse) => {
    if (!canUse && mapStore.settings.engine === MapEngine.MAPBOX) {
      setMapEngine(MapEngine.MAPLIBRE)
    }
  })

  watch(canUseImmersiveEngine, (canUse) => {
    if (!canUse && mapStore.settings.engine === MapEngine.IMMERSIVE) {
      setMapEngine(MapEngine.MAPLIBRE)
    }
  })

  function canInitializeMapEngine(mapEngine: MapEngine): boolean {
    switch (mapEngine) {
      case MapEngine.MAPBOX:
        return integrationsStore.isMapboxEngineActive && canUseMapboxEngine.value
      case MapEngine.MAPLIBRE:
        return true // MapLibre always works
      case MapEngine.IMMERSIVE:
        return canUseImmersiveEngine.value
      case MapEngine.RESSEL:
        return canUseResselEngine.value
      default:
        return false
    }
  }

  /** Bumped by destroy(), so a map waiting on its engine's code is dropped. */
  let mapGeneration = 0

  /**
   * Starts the map. Synchronous, except the first time Mapbox, ImmersiveMap or
   * Ressel is used: its code loads first, and the strategy comes back in a promise.
   */
  function initializeMap(
    container: HTMLElement,
    mapEngine: MapEngine,
  ): MapStrategy | null | Promise<MapStrategy | null> {
    mapContainer = container as HTMLElement

    const loading = loadMapEngine(resolveEngine(mapEngine), resselFailedToStart)
    if (loading) {
      const generation = mapGeneration
      return loading.then(() =>
        generation === mapGeneration && mapContainer === container
          ? initializeMap(container, mapEngine)
          : null,
      )
    }

    // Fall back to MapLibre if user doesn't have premium access to Mapbox
    const effectiveEngine = resolveEngine(mapEngine)
    if (effectiveEngine !== mapEngine) {
      mapStore.useEngine(effectiveEngine, mapEngine === MapEngine.RESSEL)
    }

    // Check if we can initialize this map engine
    if (!canInitializeMapEngine(effectiveEngine)) {
      console.warn(
        `Cannot initialize ${effectiveEngine}: missing credentials or unsupported engine`,
      )
      return null
    }

    return createStrategy(container, effectiveEngine)
  }

  /** Builds the engine's strategy in the container and wires the service to it. */
  function createStrategy(container: HTMLElement, engine: MapEngine): MapStrategy {
    mapStrategy = getMapStrategy(
      container,
      engine,
      getMapEngineCredentials(engine),
      storedLocale.value,
    )
    mapStore.setMapStrategy(mapStrategy)

    bindMapEvents()

    return mapStrategy
  }

  // Tracks per-zoom state that is closed over by a 'move' listener.
  // Scoped to the module so that rebinding on engine switch resets it cleanly.
  let previousZoom: number | null = null
  /** Last known globe state, so padding is only reset when it flips. */
  let wasGlobeRendering: boolean | null = null

  /**
   * Bind all mapEventBus listeners used by the service.
   *
   * This is split out of initializeMap() so setMapEngine() can call it after
   * recreating the strategy. Without this, switching engines leaves the bus
   * with no listeners (destroy() unbinds them) — which is why layers were
   * "forgotten" after an engine switch: onStyleLoad() never fired, so
   * initializeLayers() was never called on the new map.
   *
   * All listeners registered here must also be removed by unbindMapEvents()
   * in destroy(), otherwise we'll accumulate duplicates across engine swaps.
   */
  // mitt's off(type) with no handler drops every listener for that type,
  // including other modules'. Track ours so we can remove exactly those.
  const mapEventUnbinders: (() => void)[] = []

  function bindMapEvent<K extends keyof MapEvents>(
    event: K,
    handler: (data: MapEvents[K]) => void,
  ) {
    mapEventBus.on(event, handler)
    mapEventUnbinders.push(() => mapEventBus.off(event, handler))
  }

  function bindMapEvents() {
    bindMapEvent('imagery:refused', () => {
      photorealisticRefused.value = true
    })

    bindMapEvent('load', async () => {
      onMapLoad()
    })

    bindMapEvent('style.load', async () => {
      onStyleLoad()
    })

    bindMapEvent('overlays.ready', onOverlaysReady)

    bindMapEvent('restyle', () => {
      const restylers = [
        placePolygonLayerService.updatePlacePolygonColors,
        searchResultsLayerService.restyleSearchResultsLayer,
        recentPlacesLayerService.restyleRecentPlacesLayer,
        collectionMarkersLayerService.restyleCollectionMarkersLayer,
        portolanTransitService.restylePortolanTransit,
      ]
      for (const restyle of restylers) {
        try {
          restyle(mapStrategy)
        } catch (error) {
          console.error('[map] overlay restyle failed', error)
        }
      }
    })

    bindMapEvent('move', data => {
      mapStore.emit('move', data)
    })

    bindMapEvent('moveend', data => {
      mapStore.setMapCamera(data)
    })

    bindMapEvent('indoor', focus => {
      mapStore.indoorFocus = focus
    })

    // When the user finishes a manual rotation, snap to north and/or the local
    // city's street grid, per the snap settings.
    bindMapEvent('rotateend', () => {
      snapRotation()
    })

    // Track rotation/pitch state for conditional control visibility
    bindMapEvent('move', data => {
      const wasRotatedOrPitched = isRotatedOrPitched.value
      isRotatedOrPitched.value = cameraRotatedOrPitched(data.bearing, data.pitch)

      // Detect if user is actively rotating
      if (wasRotatedOrPitched !== isRotatedOrPitched.value || isRotatedOrPitched.value) {
        isCurrentlyRotating.value = true
        if (rotatingHideTimeout) clearTimeout(rotatingHideTimeout)
        rotatingHideTimeout = setTimeout(() => {
          if (!isRotatedOrPitched.value) {
            isCurrentlyRotating.value = false
          }
        }, CONTROL_HIDE_DELAY)
      }
    })

    // Whether padding applies depends on the sphere being on screen, and that
    // answer changes with zoom alone — no panel moves, so nothing else would
    // re-run it. Only on the crossing: `setPadding` rebuilds every matrix, and
    // `move` fires continuously through a gesture.
    wasGlobeRendering = null
    bindMapEvent('move', () => {
      const sphere = mapStrategy?.isSphereVisible() ?? false
      if (sphere === wasGlobeRendering) return
      wasGlobeRendering = sphere
      updateMapPadding()
    })

    // Track zoom state for conditional control visibility
    previousZoom = null
    bindMapEvent('move', data => {
      const { zoom } = data
      if (zoomChanged(previousZoom, zoom)) {
        isCurrentlyZooming.value = true
        if (zoomingHideTimeout) clearTimeout(zoomingHideTimeout)
        zoomingHideTimeout = setTimeout(() => {
          isCurrentlyZooming.value = false
        }, CONTROL_HIDE_DELAY)
      }
      previousZoom = zoom
    })

    bindMapEvent('click:mapillary-image', ({ lngLat, image }) => {
      if (image) {
        mapStrategy.flyTo({
          center: lngLat,
        })
        const location = {
          name: AppRoute.STREET,
          params: { id: image.id },
        }
        // Moving between panos while already in street view replaces the URL,
        // so hopping along the map dots doesn't pile up browser-history
        // entries — otherwise Close would step back through every pano visited
        // instead of exiting street view.
        if (router.currentRoute.value.name === AppRoute.STREET) {
          router.replace(location)
        } else {
          router.push(location)
        }
      }
    })

    // Warm details while a touch action waits through the double-tap window.
    bindMapEvent('poi:preview', async ({ poi }) => {
      const { usePlaceService } = await import('@/services/place/place.service')
      void usePlaceService().prefetchPlaceDetails(
        `${poi.poiType}/${poi.osmId}`,
        'osm',
      )
    })

    bindMapEvent('click', async data => {
      // Only handle POI clicks — ignore empty map clicks
      if (!data.poi) return

      const { usePlaceService } = await import('@/services/place/place.service')
      const placeService = usePlaceService()

      const partialPlace = poiPartialPlace(data.poi, data.lngLat, new Date().toISOString())

      placeService.setPartialPlace(partialPlace)

      router.push({
        name: AppRoute.PLACE,
        params: {
          type: data.poi.poiType,
          id: data.poi.osmId,
        },
      })
    })
  }

  /**
   * Symmetric counterpart to bindMapEvents(). Must unbind every event that
   * bindMapEvents() subscribed to — otherwise each engine switch will leak
   * a stale listener that still references the destroyed strategy.
   */
  function unbindMapEvents() {
    for (const unbind of mapEventUnbinders) unbind()
    mapEventUnbinders.length = 0
  }

  function locateUser() {
    const geo = useGeolocationService()
    // Called from the locate button — a user gesture — so this is our chance
    // to prompt for compass access on iOS, which powers the direction beam.
    void useOrientationService().requestPermission()
    const speed = mapStore.settings.locateFlySpeed ?? LocateFlySpeed.NORMAL

    function goToLocation() {
      const { fly, camera } = locateMove(speed, geo.lngLat.value!)
      if (fly) flyTo(camera)
      else jumpTo(camera)
    }

    if (geo.hasLocation.value) {
      goToLocation()
    } else {
      geo.resume()
      const stopWatch = watch(geo.hasLocation, (has) => {
        if (has) {
          goToLocation()
          stopWatch()
        }
      })
    }
  }

  // Allowing location from the browser prompt flies there, as if the locate button were pressed.
  watch(
    () => useGeolocationService().permissionState.value,
    async (state, previous) => {
      if (state !== 'granted' || previous !== 'prompt') return
      if (!isMapReady.value) await new Promise<void>(resolve => {
        const stop = watch(isMapReady, ready => { if (ready) { stop(); resolve() } })
      })
      locateUser()
    },
  )

  function onMapLoad() {
    // NOTE: Layer initialization happens in onStyleLoad() after style is fully loaded
    // This function only handles map-level setup that doesn't require the style to be loaded

    isMapReady.value = true

    // Ensure map container is properly sized after load
    resize()

  }

  /**
   * Whether the style is parsed and can take layers. Not `isStyleLoaded()`:
   * MapLibre reports that false until every source has finished loading its
   * tiles, so waiting on it landed every layer and filter change below just
   * after the first tiles were laid out, and each one sent them all back to
   * the workers to be laid out again.
   */
  function styleParsed(): boolean {
    const map = mapStrategy?.mapInstance as any
    try {
      const layers = typeof map?.getLayersOrder === 'function' ? map.getLayersOrder() : map?.getStyle?.()?.layers
      return (layers?.length ?? 0) > 0
    } catch {
      return false
    }
  }

  // An overlay that throws must not take the rest of the map with it.
  function initStep(name: string, run: () => void) {
    try {
      run()
    } catch (error) {
      console.error(`[map] ${name} failed to initialize`, error)
    }
  }

  function showQueuedTrips() {
    if (!queuedTrips.value) return
    showTrips(queuedTrips.value.trips, queuedTrips.value.visibleTripIds)
    queuedTrips.value = null
  }

  /** What an engine without a style can show of the app's own: markers, lines and areas. */
  function onOverlaysReady() {
    initStep('settings', setConfigProperties)
    initStep('place polygons', () => {
      placePolygonLayerService.initializePlacePolygonLayers(mapStrategy)
      placePolygonLayerService.updatePlacePolygonColors(mapStrategy)
    })
    initStep('markers', () => markerLayersService.initializeMarkerLayers(mapStrategy, fitBounds))
    initStep('search results', () => searchResultsLayerService.initializeSearchResultsLayer(mapStrategy))
    initStep('notes', () => notesLayerService.initializeNotesLayer(mapStrategy))
    initStep('recent places', () => recentPlacesLayerService.initializeRecentPlacesLayer(mapStrategy))
    initStep('bookmarks', () => bookmarksLayerService.initializeBookmarksLayer(mapStrategy))
    initStep('collection markers', () => collectionMarkersLayerService.initializeCollectionMarkersLayer(mapStrategy))
    initStep('timeline', () => timelineLayerService.initializeTimelineLayer(mapStrategy, fitBounds))
    initStep('layers', () => layersService.initializeLayers(layers.value, mapStrategy))
    initStep('basemap groups', showBasemapGroups)
    useLayerAppearanceStore()
      .applyAll(mapStrategy)
      .catch(error => console.error('[map] layer appearances failed to apply', error))
    initStep('environment', () => environmentDataService.initializeEnvironmentData(mapStrategy))
    initStep('portolan transit', () => usePortolanTransitStore().handleStyleLoad(mapStrategy))
    initStep('trips', showQueuedTrips)
    if (mapStore.settings.startupLocation === StartupLocation.LOCATE_ME) locateUser()
  }

  function showBasemapGroups() {
    for (const { basemapGroup, visible } of layersStore.allLayerGroups) {
      if (basemapGroup) mapStrategy.setBasemapGroup(basemapGroup, visible)
    }
  }

  // Without a cache the layers can arrive after the map was set up without them.
  watch(() => layersStore.isLoadingLayers, loading => {
    if (loading || !mapStrategy || !(isMapReady.value || styleParsed())) return
    initStep('layers', () => layersService.initializeLayers(layers.value, mapStrategy))
    useLayerAppearanceStore()
      .applyAll(mapStrategy)
      .catch(error => console.error('[map] layer appearances failed to apply', error))
    initStep('basemap groups', showBasemapGroups)
    initStep('environment', () => environmentDataService.initializeEnvironmentData(mapStrategy))
  })

  function onStyleLoad() {
    const initializeAfterStyleLoad = () => {
      if (!styleParsed()) {
        setTimeout(initializeAfterStyleLoad, 50)
        return
      }

      // Check if any fadeBasemap layers are visible
      const hasVisibleFadeBasemapLayers = layers.value.some(l => {
        if (!l.visible) return false
        if (l.fadeBasemap) return true
        if (l.groupId) {
          const group = layersStore.allLayerGroups.find(g => g.id === l.groupId)
          return group?.fadeBasemap ?? false
        }
        return false
      })

      // Include search results layer with regular layers
      const allLayers = [
        searchResultsLayerService.createSearchResultsLayer(),
        ...layers.value,
      ]
      initStep('layers', () =>
        layersService.initializeLayers(allLayers, mapStrategy),
      )

      useLayerAppearanceStore()
        .applyAll(mapStrategy)
        .catch(error => console.error('[map] layer appearances failed to apply', error))

      // Groups whose cartography the basemap draws — the cycling tint is the
      // road layer itself, recoloured. `setStyle` brings those back hidden, and
      // only a toggle switched them on, so without this a reload or a theme
      // change silently drops the layer while the group still reads as on.
      initStep('basemap groups', showBasemapGroups)

      // Initialize place polygon layers
      initStep('place polygons', () => {
        placePolygonLayerService.initializePlacePolygonLayers(mapStrategy)
        // Update polygon colors to match current theme
        placePolygonLayerService.updatePlacePolygonColors(mapStrategy)
      })

      // Initialize marker layers - they will automatically sync with store
      // state. The smart `fitBounds` goes with them so route isolation frames
      // a transit line inside the visible map area rather than under the
      // LeftSheet, and re-fits once the drawer stops animating.
      initStep('markers', () =>
        markerLayersService.initializeMarkerLayers(mapStrategy, fitBounds),
      )

      // Initialize notes layer for OSM notes overlay
      initStep('notes', () =>
        notesLayerService.initializeNotesLayer(mapStrategy),
      )

      initStep('recent places', () =>
        recentPlacesLayerService.initializeRecentPlacesLayer(mapStrategy),
      )

      // Initialize the saved places overlay (bookmarks + decrypted E2EE
      // points). Runs on every style.load because setStyle drops the source,
      // the layers AND the registered icon images.
      initStep('bookmarks', () =>
        bookmarksLayerService.initializeBookmarksLayer(mapStrategy),
      )

      initStep('collection markers', () =>
        collectionMarkersLayerService.initializeCollectionMarkersLayer(mapStrategy),
      )

      // Fill the Environment vector layers (perimeters, smoke) with data —
      // the layers themselves are default-layer templates that render natively.
      initStep('environment', () =>
        environmentDataService.initializeEnvironmentData(mapStrategy),
      )

      // Initialize timeline layer (stops + path lines) — rendered when the
      // /timeline page populates the timeline store. Pass the smart
      // `fitBounds` so the route is framed inside the visible map area (not
      // under the LeftSheet drawer) and re-fits once the drawer settles.
      initStep('timeline', () =>
        timelineLayerService.initializeTimelineLayer(mapStrategy, fitBounds),
      )

      // Portolan transit ribbons (streamed from Barrelman through the
      // server proxy). Requires the maplibre-gl transit fork; the service
      // no-ops on other engines. The Transit layer group's master switch
      // owns the toggle; the store re-applies the service-time and class
      // filters the style reload just dropped.
      initStep('portolan transit', () =>
        usePortolanTransitStore().handleStyleLoad(mapStrategy),
      )

      // Apply config properties AFTER all sources/layers are added,
      // because setConfigProperties modifies the map style (e.g. removeImport)
      // which can temporarily make isStyleLoaded() return false and cause
      // deferred addSource calls to lose their layers.
      setConfigProperties()

      // Apply faded basemap if any fadeBasemap layers are visible
      if (hasVisibleFadeBasemapLayers && mapStrategy) {
        const themeStore = useThemeStore()
        const shouldUseFaded = !themeStore.isDark
        mapStrategy.setMapColorTheme(
          shouldUseFaded ? MapColorTheme.FADED : MapColorTheme.DEFAULT,
        )
      }

      // Hide native transit labels if any transit layers are visible
      const hasVisibleTransitLayers = layers.value.some(
        l => l.type === LayerType.TRANSIT && l.visible,
      )
      if (hasVisibleTransitLayers && mapStrategy) {
        mapStrategy.setTransitLabels(false)
      }

      // Show queued trips if any
      showQueuedTrips()

      // Note: Waypoint markers are automatically managed by WaypointsLayer

      // Trigger geolocation flyTo after style + layers are fully ready
      if (mapStore.settings.startupLocation === StartupLocation.LOCATE_ME) {
        locateUser()
      }
    }

    // Start the initialization process
    initializeAfterStyleLoad()
  }

  function setConfigProperties() {
    mapStrategy?.setPoiLabels(effectivePoiLabels.value)
    mapStrategy?.setRoadLabels(mapStore.settings.roadLabels)
    mapStrategy?.setTransitLabels(mapStore.settings.transitLabels)
    mapStrategy?.setPlaceLabels(mapStore.settings.placeLabels)
    mapStrategy?.setMap3dTerrain(terrain3d.value)
    mapStrategy?.setMap3dBuildings(buildings3d.value)
    mapStrategy?.setMap3dObjects(objects3d.value)
    mapStrategy?.setShadowMode(shadows.value)
    mapStrategy?.setPlantDay(plantDay.value)
    mapStrategy?.setSeasons(mapStore.settings.seasons ?? true)
    mapStrategy?.setHillshade(mapStore.settings.hillshade ?? true)
    mapStrategy?.setSunByTime(mapStore.settings.sunByTime ?? true)
    mapStrategy?.setHdRoads(mapStore.hdRoads)
    mapStrategy?.setIndoorMaps(mapStore.settings.indoorMaps)
  }

  function calculateMapPadding() {
    if (!mapContainer) return null
    return calculateCameraPadding(
      toContainerRect(
        appStore.visibleMapArea,
        mapContainer.getBoundingClientRect(),
      ),
      mapContainer.clientWidth,
      mapContainer.clientHeight,
    )
  }

  // Helper function to adjust camera center based on visible map area
  // Note: This is used for manual camera operations (flyTo/jumpTo)
  // Automatic padding adjustment is handled by the visibleMapArea watcher
  function adjustCameraForVisibleCenter(
    camera: Partial<MapCamera>,
  ): Partial<MapCamera> {
    const adjustedCamera = { ...camera }

    // If padding is already provided in the camera object, use it as-is
    if (camera.padding) {
      return adjustedCamera
    }

    try {
      const paddingResult = calculateMapPadding()

      if (!paddingResult || !mapStrategy) {
        return adjustedCamera
      }

      // Set padding to ensure the camera operation respects the visible area
      adjustedCamera.padding = effectiveMapPadding() ?? paddingResult.padding
      return adjustedCamera
    } catch (error) {
      console.warn('Error adjusting camera for visible map area:', error)
      return camera
    }
  }

  function flyTo(camera: Partial<MapCamera>) {
    const adjustedCamera = adjustCameraForVisibleCenter(camera)
    // A padding change mid-flight is a jumpTo that would stop the flight dead.
    paddingHold.begin((camera.duration ?? 1000) + 100)
    mapStrategy.flyTo(adjustedCamera)
  }

  function jumpTo(camera: Partial<MapCamera>) {
    const adjustedCamera = adjustCameraForVisibleCenter(camera)
    mapStrategy.jumpTo(adjustedCamera)
  }

  // Tracks the in-flight fitBounds so we can cancel/re-fire if the
  // `visibleMapArea` keeps changing (e.g. the mobile bottom sheet is still
  // animating open when the caller fits).
  let pendingFit: {
    bounds: { minLat: number; minLng: number; maxLat: number; maxLng: number }
    options: FitBoundsOptions | undefined
    lastRefitKey: string
    stopWatch: (() => void) | null
    stopTimer: ReturnType<typeof setTimeout> | null
    settleTimer: ReturnType<typeof setTimeout> | null
  } | null = null

  /**
   * Padding is held while a fit is easing, then applied once it lands.
   *
   * `map.setPadding()` is a `jumpTo` underneath on both engines, and `jumpTo`
   * calls `stop()` — so applying padding mid-flight kills the animation
   * wherever the ease had got to. A drawer slide does exactly that: it
   * republishes `visibleMapArea` every frame, and each frame would cancel the
   * fit that opened alongside it, which is why a route framed correctly only
   * when the panel happened to be open already.
   *
   * Nothing is lost by waiting. A fit resolves padding into the camera it is
   * easing toward and interpolates it along the way, so the padding is already
   * right for the whole flight; ours only has to be correct once the camera is
   * still again.
   */
  const paddingHold = createAnimationHold(() => {
    const padding = effectiveMapPadding()
    if (!padding) return
    setPaddingPreservingScreen({
      top: padding.top ?? 0,
      bottom: padding.bottom ?? 0,
      left: padding.left ?? 0,
      right: padding.right ?? 0,
    })
    fitOwesPadding = false
  })

  /**
   * A fit cleared the transform padding and framed against the obstruction
   * itself. Until that padding is restored, restoring it must not move the
   * scene, even when it lands late (a cold load readies the map after the fit).
   */
  let fitOwesPadding = false
  let paddingAfterMove = false
  const heldPointers = trackHeldPointers(() => mapContainer, () => updateMapPadding())
  tryOnScopeDispose(() => heldPointers.dispose())

  /**
   * Change the transform padding without moving anything on screen.
   *
   * `setPadding` keeps the geographic centre pinned to the (moving) focal
   * point, so applying it shifts the whole scene by half the padding delta.
   * That is wanted when a drawer slides over a map at rest — the world steps
   * aside — and exactly wrong around a fit, which has already framed its
   * bounds for the final layout: the engines size `cameraForBounds` against
   * the CURRENT transform padding plus the options padding, so the fit bakes
   * the obstruction in and a later ordinary `setPadding` would shift the
   * framed route out from where the fit put it. This compensates the centre
   * by the focal-point delta so the padding lands and the pixels stay put.
   */
  function setPaddingPreservingScreen(padding: {
    top: number
    bottom: number
    left: number
    right: number
  }) {
    const m = mapStrategy?.mapInstance
    if (!m) return
    if (!m.getPadding || !m.project || !m.unproject) {
      m.setPadding?.(padding)
      return
    }
    const { dx, dy } = paddingShift(m.getPadding(), padding)
    if (!dx && !dy) {
      m.setPadding(padding)
      return
    }
    const at = m.project(m.getCenter())
    const center = m.unproject([at.x + dx, at.y + dy])
    m.jumpTo({ center, padding })
  }

  function _fitBoundsNow(
    bounds: { minLat: number; minLng: number; maxLat: number; maxLng: number },
    options: FitBoundsOptions | undefined,
  ) {
    if (!mapStrategy || !mapContainer) return

    // Obstruction-aware, viewport-proportional padding. Callers can pass
    // `options.padding` (number or per-side object) for ADDITIONAL margin
    // on top of the computed one — useful for cases that want an extra
    // buffer around the fitted content beyond the default breathing room.
    const basePadding = calculateFitPadding(
      toContainerRect(
        appStore.visibleMapArea,
        mapContainer.getBoundingClientRect(),
      ),
      mapContainer.clientWidth,
      mapContainer.clientHeight,
    )

    const finalOptions = {
      // Cap at building-level zoom so fitting to a tiny geometry (single
      // POI polygon, short route segment) doesn't rocket past street
      // level. Callers can override via `options.maxZoom`.
      maxZoom: 19,
      ...options,
      padding: withExtraPadding(basePadding, options?.padding),
    }

    // The obstruction is baked into the options above, so any transform
    // padding still on the map would be counted twice — both engines size
    // `cameraForBounds` against transform padding PLUS options padding.
    // Clear it (without moving the scene); the hold's release restores it
    // the same way once the ease has landed.
    setPaddingPreservingScreen({ top: 0, bottom: 0, left: 0, right: 0 })
    fitOwesPadding = true

    // Both strategies fall back to 1000ms when a caller omits it. The hold is
    // strictly time-based — see createAnimationHold for why `moveend` cannot
    // be trusted to mean the ease is over.
    paddingHold.begin((finalOptions.duration ?? 1000) + 100)

    mapStrategy.fitBounds(bounds, finalOptions)
  }

  function fitBounds(
    bounds: { minLat: number; minLng: number; maxLat: number; maxLng: number },
    options?: FitBoundsOptions,
  ) {
    if (!mapStrategy || !mapContainer) return

    // Fire once against the current visibleMapArea. If a drawer is still
    // animating (mobile bottom sheet opening, desktop left sheet sliding
    // in), we also queue a deferred "final" re-fit: we let the drawer
    // settle, then fit again against the final padding. Unlike flyTo
    // (which only sets center + zoom and lets the runtime `setPadding`
    // watcher shift the visual center later), fitBounds bakes the
    // padding into the resolved camera — if we only fit once against a
    // partial area, the polygon lands off-center in the final state.
    _fitBoundsNow(bounds, options)

    // Tear down any in-flight pending re-fit from a previous call.
    if (pendingFit?.stopWatch) pendingFit.stopWatch()
    if (pendingFit?.stopTimer) clearTimeout(pendingFit.stopTimer)
    if (pendingFit?.settleTimer) clearTimeout(pendingFit.settleTimer)

    const initialKey = areaKey(appStore.visibleMapArea)

    // Watch for visibleMapArea changes for a settle window. On each
    // change, reset a stability timer; when the timer fires (no change
    // for SETTLE_MS), re-fit if the area moved meaningfully from the
    // initial call. Re-fitting mid-animation would interrupt the in-
    // flight Mapbox camera animation and cause a visible jerk, so we
    // only re-fit once things are still.
    const SETTLE_MS = 120
    const MAX_WAIT_MS = 600

    const triggerSettledRefit = () => {
      if (!pendingFit) return
      const currentKey = areaKey(appStore.visibleMapArea)
      if (currentKey !== pendingFit.lastRefitKey) {
        pendingFit.lastRefitKey = currentKey
        _fitBoundsNow(pendingFit.bounds, pendingFit.options)
      }
      // Keep watching in case another drawer animation starts; the
      // maxWait timer below caps total work.
    }

    const stopWatch = watch(
      () => appStore.visibleMapArea,
      () => {
        if (!pendingFit) return
        if (pendingFit.settleTimer) clearTimeout(pendingFit.settleTimer)
        pendingFit.settleTimer = setTimeout(triggerSettledRefit, SETTLE_MS)
      },
      { flush: 'post' },
    )

    const stopTimer = setTimeout(() => {
      if (!pendingFit) return
      if (pendingFit.settleTimer) clearTimeout(pendingFit.settleTimer)
      pendingFit.stopWatch?.()
      pendingFit = null
    }, MAX_WAIT_MS)

    pendingFit = {
      bounds,
      options,
      lastRefitKey: initialKey,
      stopWatch,
      stopTimer,
      settleTimer: null,
    }
  }

  let engineRequest = 0

  function setMapEngine(mapEngine: MapEngine, temporary = false) {
    // User explicitly selecting Mapbox without premium → redirect to account billing
    if (mapEngine === MapEngine.MAPBOX && !canUseMapboxEngine.value) {
      router.push({ name: AppRoute.ACCOUNT, hash: '#plan' })
      return
    }
    if (mapEngine === MapEngine.IMMERSIVE && !canUseImmersiveEngine.value) return
    if (mapEngine === MapEngine.RESSEL && !canUseResselEngine.value) return

    // The current map stays up while the new engine's code loads, unless
    // another engine is asked for in the meantime.
    const request = ++engineRequest
    if (mapEngine === MapEngine.RESSEL) resselFailed = false
    const loading = loadMapEngine(mapEngine, resselFailedToStart)
    if (loading) {
      void loading.then(() => {
        if (request !== engineRequest) return
        if (mapEngine === MapEngine.RESSEL && !ressel) return
        setMapEngine(mapEngine)
      })
      return
    }

    const trips = directionsStore.trips
    const visibleTripIds = mapStrategy?.shownTripIds()
    const waiting = queuedTrips.value
    const selectedPlace = mapStrategy?.markers.get(MarkerIds.SELECTED_POI)?.getLngLat()
    destroy()
    isMapReady.value = false // Reset map ready state
    // The new map draws the trips the old one showed.
    queuedTrips.value = trips && visibleTripIds?.size ? { trips, visibleTripIds } : waiting
    mapStore.useEngine(mapEngine, temporary)

    // The two engines draw different sets of projections. Carrying a
    // Mapbox-only one into MapLibre would leave the setting naming a shape the
    // map is not drawing, and its picker with nothing selected.
    if (!ENGINE_PROJECTIONS[mapEngine].includes(mapStore.settings.projection)) {
      mapStore.settings.projection = MapProjection.MERCATOR
    }

    // Only initialize map if we have a container
    if (!mapContainer) {
      console.warn('Cannot switch map engine: map container not initialized')
      return
    }

    // Check if we can initialize this map engine
    if (!canInitializeMapEngine(mapEngine)) {
      console.warn(
        `Cannot switch to ${mapEngine}: missing credentials or unsupported engine`,
      )
      return
    }

    // Re-binds the bus listeners too: destroy() above removed them all, and
    // without them the new map would never fire onMapLoad / onStyleLoad.
    createStrategy(mapContainer, mapEngine)
    if (selectedPlace) mapStrategy?.addMarker(MarkerIds.SELECTED_POI, selectedPlace)
  }

  function setMapProjection(projection: MapProjection) {
    mapStore.settings.projection = projection
  }

  watch(
    () => mapStore.settings.projection,
    projection => {
      mapStrategy?.setMapProjection(projection)
    },
  )

  function toggle3dTerrain(value?: boolean) {
    const newValue = value ?? !mapStore.settings.terrain3d
    mapStore.settings.terrain3d = newValue

    // Raised ground with flat buildings reads as a bug, so terrain brings the
    // skyline with it.
    if (newValue && !mapStore.settings.buildings3d) {
      toggle3dBuildings(true)
    }
  }

  function toggle3dBuildings(value?: boolean) {
    const newValue = value ?? !mapStore.settings.buildings3d
    mapStore.settings.buildings3d = newValue

    if (!newValue && mapStore.settings.terrain3d) {
      toggle3dTerrain(false)
    }
  }

  /**
   * The scene's repeated objects — trees, and whatever joins them. Independent
   * of the buildings: they are a different kind of thing and a different cost.
   */
  function toggle3dObjects(value?: boolean) {
    mapStore.settings.objects3d = value ?? !mapStore.settings.objects3d
  }

  // Battery saver holds 3D off without touching the user's own settings.
  const powerStore = usePowerStore()
  const terrain3d = computed(() => mapStore.settings.terrain3d && !powerStore.saving)
  const buildings3d = computed(() => mapStore.settings.buildings3d && !powerStore.saving)
  const objects3d = computed(() => mapStore.settings.objects3d && !powerStore.saving)
  const shadows = computed(() => (powerStore.saving ? ShadowMode.OFF : mapStore.settings.shadows))
  // Pinned only from the developer page, so a production build always follows today.
  const plantDay = computed(() => (import.meta.env.DEV ? (mapStore.settings.plantDay ?? null) : null))

  watch(terrain3d, value => mapStrategy?.setMap3dTerrain(value))
  watch(buildings3d, value => mapStrategy?.setMap3dBuildings(value))
  watch(objects3d, value => mapStrategy?.setMap3dObjects(value))
  watch(shadows, mode => mapStrategy?.setShadowMode(mode))
  watch(plantDay, day => mapStrategy?.setPlantDay(day))
  watch(() => mapStore.settings.seasons, value => mapStrategy?.setSeasons(value ?? true))
  watch(() => mapStore.settings.hillshade, value => mapStrategy?.setHillshade(value ?? true))
  watch(() => mapStore.settings.sunByTime, value => mapStrategy?.setSunByTime(value ?? true))
  watch(
    () => powerStore.saver === 'extreme',
    value => mapStrategy?.setRoadsOnly(value),
  )
  watch(
    () => powerStore.saver,
    saver => mapStrategy?.setRenderBudget(mapRenderBudget(saver)),
  )

  function togglePoiLabels(value?: boolean) {
    mapStore.settings.poiLabels = value ?? !mapStore.settings.poiLabels
  }

  // Basemap POIs stand down while search results or an open collection have the
  // map, so they don't compete with those markers; the stored preference returns after.
  const searchStore = useSearchStore()
  const collectionsStore = useCollectionsStore()
  const effectivePoiLabels = computed(
    () =>
      mapStore.settings.poiLabels &&
      !searchStore.hasResults &&
      !collectionsStore.openCollectionId,
  )
  watch(effectivePoiLabels, value => {
    mapStrategy?.setPoiLabels(value)
  })

  // Each of these is the same shape: flip a stored flag, push it at the
  // strategy. Kept as a table so a new one cannot land with a mismatched pair.
  const STRATEGY_TOGGLES = {
    roadLabels: (v: boolean) => mapStrategy?.setRoadLabels(v),
    transitLabels: (v: boolean) => mapStrategy?.setTransitLabels(v),
    placeLabels: (v: boolean) => mapStrategy?.setPlaceLabels(v),
    indoorMaps: (v: boolean) => mapStrategy?.setIndoorMaps(v),
  } as const

  type StrategyToggle = keyof typeof STRATEGY_TOGGLES

  function setStrategyToggle(key: StrategyToggle, value?: boolean) {
    mapStore.settings[key] = value ?? !mapStore.settings[key]
  }

  for (const [key, apply] of Object.entries(STRATEGY_TOGGLES)) {
    watch(
      () => mapStore.settings[key as StrategyToggle],
      value => apply(value),
    )
  }

  const toggleRoadLabels = (v?: boolean) => setStrategyToggle('roadLabels', v)
  const toggleTransitLabels = (v?: boolean) =>
    setStrategyToggle('transitLabels', v)
  const togglePlaceLabels = (v?: boolean) => setStrategyToggle('placeLabels', v)
  const toggleIndoorMaps = (v?: boolean) => setStrategyToggle('indoorMaps', v)

  // Not in the table: the map follows the engine's default until the user chooses.
  watch(
    () => mapStore.hdRoads,
    value => mapStrategy?.setHdRoads(value),
  )
  function toggleHdRoads(value?: boolean) {
    mapStore.settings.hdRoads = value ?? !mapStore.hdRoads
  }

  function toggleNorthUpSnap(value?: boolean) {
    // Default-on: a persisted settings object may predate this key.
    const enabled = mapStore.settings.northUpSnap !== false
    mapStore.settings.northUpSnap = value ?? !enabled
  }

  function resize() {
    mapStrategy?.resize()
  }

  /**
   * Update map padding to keep the vanishing point inside the unobstructed
   * area. Applied with setPadding (no camera animation) so changes happen
   * frame-by-frame and stay synchronized with any UI transition driving the
   * bounds change (drawer slide, sheet drag, etc.).
   */
  function updateMapPadding() {
    if (!mapStrategy || !mapContainer || !isMapReady.value) return

    // A fit is easing: applying padding now would stop it dead. Note that one
    // is owed and let the hold apply it when the camera lands.
    if (paddingHold.active) {
      paddingHold.defer()
      return
    }

    const padding = effectiveMapPadding()
    if (!padding) return

    const map = mapStrategy.mapInstance
    if (!map) return
    // setPadding is a jumpTo underneath — each call rebuilds the camera
    // matrices and repaints every layer — so skip frames where the rounded
    // answer hasn't moved. A sheet travelling through the half-screen cap
    // produces long runs of identical padding.
    const target = roundPadding(padding as Padding)
    const step = paddingStep({
      target,
      current: map.getPadding(),
      pointersHeld: heldPointers.count > 0,
      moving: !!map.isMoving?.(),
      fitOwesPadding,
    })
    switch (step) {
      case 'unchanged':
        fitOwesPadding = false
        return
      case 'wait-for-release':
        return
      case 'after-move':
        if (paddingAfterMove) return
        paddingAfterMove = true
        map.once('moveend', () => {
          paddingAfterMove = false
          updateMapPadding()
        })
        return
      case 'set-in-place':
        setPaddingPreservingScreen(target)
        fitOwesPadding = false
        return
      case 'set':
        map.setPadding(target as any)
    }
  }

  /**
   * The padding the map should be using right now.
   *
   * Normally the visible area's, so the point the map is centred on stays out
   * from behind a panel. Zeroed while the sphere reads as an object: padding
   * works by moving the focal point off the middle of the viewport, which is
   * invisible on a flat map that covers the canvas edge to edge, and glaring
   * on a disc with an obvious centre — a 400px panel leaves it sitting 200px
   * right of the middle.
   *
   * `isSphereVisible`, not `isGlobeRendering`: MapLibre's globe render path
   * runs to z12, and keying on it snapped padding off at city zooms — the
   * map shifted sideways crossing z12, and a route fit landing below it was
   * followed by a jump as its padding was taken away.
   */
  function effectiveMapPadding(): MapCamera['padding'] | null {
    const result = calculateMapPadding()
    if (!result) return null
    if (mapStrategy?.isSphereVisible()) {
      return { top: 0, bottom: 0, left: 0, right: 0 }
    }
    return result.padding
  }

  // Watch for changes in the visible map area and apply padding immediately.
  // The computed returns a fresh object per recompute, so identity alone
  // fires the watcher — a deep traversal per drag frame bought nothing.
  watch(() => appStore.visibleMapArea, updateMapPadding, {
    flush: 'post',
  })

  // Also update padding when map becomes ready
  watch(isMapReady, ready => {
    if (ready) updateMapPadding()
  })

  // After the DOM update, so colours read off the page's CSS are the new theme's.
  watch(isDark, newDark => {
    mapStrategy?.setMapTheme(newDark ? MapTheme.DARK : MapTheme.LIGHT)
  }, { flush: 'post' })

  // Watch for language preference changes and update map labels
  watch(storedLocale, newLocale => {
    // Skip if we're currently reinitializing for a language change
    if (isReinitializingForLanguage) {
      return
    }

    if (mapStrategy) {
      const needsReinit = mapStrategy.setMapLanguage(newLocale)

      // If the map needs to be reinitialized (e.g., Mapbox Standard style),
      // reinitialize with the new language
      if (needsReinit) {
        const currentEngine = mapStore.settings.engine

        // Only get camera if map is ready, otherwise use stored camera
        if (isMapReady.value) {
          const currentCamera = {
            center: mapStrategy.mapInstance.getCenter(),
            zoom: mapStrategy.mapInstance.getZoom(),
            bearing: mapStrategy.mapInstance.getBearing(),
            pitch: mapStrategy.mapInstance.getPitch(),
          }
          mapStore.setMapCamera(currentCamera)
        }

        // Set flag to prevent watcher from firing during reinitialization
        isReinitializingForLanguage = true

        // Reinitialize the map with the new language
        setMapEngine(currentEngine)

        // Reset flag after reinitialization
        setTimeout(() => {
          isReinitializingForLanguage = false
        }, 100)
      }
    }
  })

  watch(
    () => mapStore.pegman,
    (pegman, oldPegman) => {
      if (pegman) {
        mapStrategy?.setPegman(pegman)
      }
    },
  )

  watch(
    () => router.currentRoute.value.name,
    (routeName, oldRouteName) => {
      if (oldRouteName === AppRoute.STREET && routeName !== AppRoute.STREET) {
        mapStrategy?.removePegman()
      }
    },
  )

  watch(
    () => mapStore.settings.basemap,
    basemap => {
      mapStrategy?.setBasemap(basemap)
    },
  )

  watch(imageryStack, stack => mapStrategy?.setSatelliteImagery(stack))

  watch(
    () => mapStore.settings.mapStyle,
    styleId => {
      if (styleId) {
        mapStrategy?.setMapStyle(styleId)
      }
    },
  )

  // Watch for trip changes - handles route rendering
  // Note: Instruction markers are automatically managed by layers.service
  watch(
    () => directionsStore.trips,
    trips => {
      if (trips) {
        // Show the first trip by default (recommended or first in list)
        const firstTrip = leadTrip(trips.trips)
        const defaultTripIds = firstTrip
          ? new Set([firstTrip.id])
          : new Set<string>()

        if (isMapReady.value && mapStrategy) {
          showTrips(trips, defaultTripIds)
        } else {
          queuedTrips.value = { trips, visibleTripIds: defaultTripIds }
        }
      } else {
        if (mapStrategy) {
          mapStrategy.unsetTrips()
        }
        queuedTrips.value = null
      }
    },
  )

  // Note: selectedTripId changes are handled by setVisibleTrips(), showAllTrips(), 
  // and showOnlyWaypoints() which explicitly call showTrips().
  // Instruction markers are automatically managed by marker-layers.service via its own watcher.

  function destroy() {
    mapGeneration++
    // Reset state
    isMapReady.value = false
    queuedTrips.value = null
    mapStore.indoorFocus = null
    isRotatedOrPitched.value = false
    isCurrentlyRotating.value = false
    isCurrentlyZooming.value = false

    // Clear any pending timeouts
    if (rotatingHideTimeout) {
      clearTimeout(rotatingHideTimeout)
      rotatingHideTimeout = null
    }
    if (zoomingHideTimeout) {
      clearTimeout(zoomingHideTimeout)
      zoomingHideTimeout = null
    }
    if (pendingFit) {
      pendingFit.stopWatch?.()
      if (pendingFit.stopTimer) clearTimeout(pendingFit.stopTimer)
      if (pendingFit.settleTimer) clearTimeout(pendingFit.settleTimer)
      pendingFit = null
    }

    // Destroy marker layers
    markerLayersService.destroyMarkerLayers()

    // Clean up search results layer
    if (mapStrategy) {
      searchResultsLayerService.removeSearchResultsLayer(mapStrategy)
      bookmarksLayerService.removeBookmarksLayer(mapStrategy)
      collectionMarkersLayerService.removeCollectionMarkersLayer(mapStrategy)
      recentPlacesLayerService.removeRecentPlacesLayer(mapStrategy)
      timelineLayerService.destroyTimelineLayer(mapStrategy)
    }

    // Unbind the portolan renderer's map listeners and drop its layers
    portolanTransitService.teardownPortolanTransit()

    // Remove every listener registered by bindMapEvents().
    unbindMapEvents()
    mapStrategy?.destroy() // Remove map instance
  }

  /**
   * Get the geographic bounds of the visible (unobstructed) map area.
   * Uses appStore.visibleMapArea to account for left sheet, bottom sheet,
   * and other obstructing components, then unprojects the corners to
   * geographic coordinates. Falls back to full viewport bounds.
   */
  /** The area the sheet and panels leave visible, in the map container's pixels. */
  function visibleContainerArea() {
    const viewportArea = appStore.visibleMapArea
    if (!viewportArea || !viewportArea.width || !viewportArea.height) return null
    // `unproject` reads container-relative pixels, and the obstruction
    // bounds are viewport-relative — on desktop the sidebar sits between
    // the two origins.
    return mapContainer
      ? toContainerRect(viewportArea, mapContainer.getBoundingClientRect())
      : viewportArea
  }

  function getVisibleBounds(): MapBounds | null {
    const map = mapStrategy?.mapInstance
    if (!map?.unproject) return mapStrategy?.getBounds() || null

    const visibleArea = visibleContainerArea()
    if (!visibleArea) return mapStrategy?.getBounds() || null

    // Unproject the four corners of the visible area rect (pixel → lng/lat)
    const nw = map.unproject([visibleArea.x, visibleArea.y])
    const ne = map.unproject([visibleArea.x + visibleArea.width, visibleArea.y])
    const sw = map.unproject([visibleArea.x, visibleArea.y + visibleArea.height])
    const se = map.unproject([visibleArea.x + visibleArea.width, visibleArea.y + visibleArea.height])

    if (!nw || !ne || !sw || !se) return mapStrategy?.getBounds() || null

    return boundsOfPoints([nw, ne, sw, se])
  }

  function showTrips(trips: TripsResponse, visibleTripIds: Set<string>) {
    if (!mapStrategy?.setTrips(trips, visibleTripIds)) return
    const bounds = tripsBounds(trips, visibleTripIds)
    // Hovering down the list, the trips between the same two places mostly fit the view already; refitting each one swings the camera.
    if (bounds && !isFramed(bounds)) fitBounds(bounds, { duration: 1000 })
  }

  /** The visible map already holds `bounds`, spanning at least `fill` of it one way or the other. */
  function isFramed(bounds: LatLngBounds, fill?: number): boolean {
    const map = mapStrategy?.mapInstance
    const view = visibleContainerArea()
    if (!map?.project || !view) return false
    const corners = [
      [bounds.minLng, bounds.minLat], [bounds.maxLng, bounds.minLat],
      [bounds.minLng, bounds.maxLat], [bounds.maxLng, bounds.maxLat],
    ].map(([lng, lat]) => map.project([lng, lat]))
    const xs = corners.map(p => p.x)
    const ys = corners.map(p => p.y)
    const x = Math.min(...xs)
    const y = Math.min(...ys)
    return boxFillsView({ x, y, width: Math.max(...xs) - x, height: Math.max(...ys) - y }, view, fill)
  }

  /**
   * Set which trips are visible on the map
   */
  function setVisibleTrips(tripIds: string[]) {
    const trips = directionsStore.trips
    if (!trips) {
      return
    }

    const visibleTripIds = new Set(tripIds)

    // Update selectedTripId to trigger instruction markers update
    if (visibleTripIds.size === 1) {
      const [tripId] = visibleTripIds
      directionsStore.setSelectedTripId(tripId)
    } else {
      // Clear selected trip when showing multiple or no trips
      directionsStore.setSelectedTripId(null)
    }

    if (isMapReady.value && mapStrategy) {
      showTrips(trips, visibleTripIds)
    } else {
      queuedTrips.value = { trips, visibleTripIds }
    }
  }

  /**
   * Show specific trip on hover (route line + instruction markers)
   */
  function showTripOnHover(tripId: string) {
    const trips = directionsStore.trips
    if (!trips) return

    setVisibleTrips([tripId])
  }

  /**
   * Map events
   */
  function on<K extends keyof MapEvents>(
    event: K,
    handler: (data: MapEvents[K]) => void,
  ) {
    mapStore.on(event, handler)
  }

  function off<K extends keyof MapEvents>(
    event: K,
    handler: (data: MapEvents[K]) => void,
  ) {
    mapStore.off(event, handler)
  }

  function zoomIn() {
    mapStrategy?.zoomIn()
  }

  function zoomOut() {
    mapStrategy?.zoomOut()
  }

  function resetNorth() {
    mapStrategy?.resetNorth()
  }

  /**
   * Snap the map's rotation when a manual rotation gesture ends: to true north
   * (if "snap to north" is enabled) and/or to the local city's street grid (if
   * enabled and over a known gridded city), whichever aligned bearing is
   * closest. We disable the engine's built-in bearingSnap and do north snapping
   * here too, so both toggles take effect live without recreating the map.
   * Invoked once a user rotation settles and from the compass drag handler.
   */
  function snapRotation() {
    const map = mapStrategy?.mapInstance
    if (!map) return

    const best = rotationSnapBearing({
      bearing: map.getBearing(),
      center: map.getCenter(),
      northUpSnap: mapStore.settings.northUpSnap,
      gridSnapMode: mapStore.settings.gridSnapMode,
    })
    if (best === null) return

    map.easeTo({ bearing: best, duration: 300 })
  }

  return {
    captureSnapshot(signal: AbortSignal) {
      const map = mapStrategy?.mapInstance
      return map ? captureMapSnapshot(map, signal) : Promise.resolve(null)
    },
    initializeMap,
    resize,
    flyTo,
    jumpTo,
    fitBounds,
    isFramed,
    setMapEngine,
    setMapProjection,
    toggle3dTerrain,
    toggle3dBuildings,
    toggle3dObjects,
    togglePoiLabels,
    toggleRoadLabels,
    toggleTransitLabels,
    togglePlaceLabels,
    toggleHdRoads,
    toggleIndoorMaps,
    setIndoorLevel: (level: number | null) => mapStrategy?.setIndoorLevel(level),
    requestIndoorLevel: (request: FloorRequest | null) => mapStrategy?.requestIndoorLevel(request),
    toggleNorthUpSnap,
    destroy,
    on,
    off,
    setPegman: mapStore.setPegman,
    clearPegman: mapStore.clearPegman,
    addMarker: (id: MarkerId, lngLat: LngLat) =>
      mapStrategy?.addMarker(id, lngLat),
    addVueMarker: (
      id: string,
      lngLat: LngLat,
      component: Component,
      props: Record<string, any> = {},
      zIndex?: number,
      dragOptions?: {
        onDragEnd: (lngLat: LngLat) => void
        onDrag?: (lngLat: LngLat) => void
      },
    ) => mapStrategy?.addVueMarker(id, lngLat, component, props, zIndex, dragOptions),
    removeMarker: (id: string) => mapStrategy?.removeMarker(id),
    setMarkerLngLat: (id: string, lngLat: LngLat) =>
      mapStrategy?.setMarkerLngLat(id, lngLat),
    removeMarkersByPrefix: (prefix: string) =>
      mapStrategy?.removeMarkersByPrefix(prefix),
    updatePlacePolygon: (place: Partial<Place> | null) =>
      placePolygonLayerService.updatePlacePolygon(mapStrategy, place),
    zoomIn,
    zoomOut,
    resetNorth,
    snapRotation,
    locate: () => locateUser(),
    setMapContainer,
    setVisibleTrips,
    showTripOnHover,
    setRouteProfile: (profile: import('@/lib/directions/route-profile-colors').RouteProfileType | null) =>
      mapStrategy?.setRouteProfile(profile),
    setSegmentRouteProfile: (
      tripId: string,
      segmentIndex: number,
      profile: import('@/lib/directions/route-profile-colors').RouteProfileType | null,
    ) => mapStrategy?.setSegmentRouteProfile(tripId, segmentIndex, profile),
    // Expose mapStrategy for layers service
    get mapStrategy() {
      return mapStrategy
    },

    // Get current map bounds (full viewport)
    getBounds() {
      return mapStrategy?.getBounds() || null
    },

    getVisibleBounds,

    // Get current map center
    getCenter() {
      return mapStrategy?.mapInstance?.getCenter() || null
    },

    // Get current map zoom level
    getZoom() {
      return mapStrategy?.mapInstance?.getZoom() || null
    },

    getContainer(): HTMLElement | null {
      return mapContainer ?? null
    },

    /** Project lng/lat to map container pixel coordinates (for measure tool hit testing). */
    project(lngLat: LngLat): { x: number; y: number } | null {
      const map = mapStrategy?.mapInstance
      if (!map?.project) return null
      const p = map.project([lngLat.lng, lngLat.lat])
      return p && typeof p.x === 'number' && typeof p.y === 'number' ? { x: p.x, y: p.y } : null
    },

    /** Map container pixel coordinates to lng/lat. */
    unproject(point: { x: number; y: number }): LngLat | null {
      const map = mapStrategy?.mapInstance
      if (!map?.unproject) return null
      const ll = map.unproject([point.x, point.y])
      return ll ? { lng: ll.lng, lat: ll.lat } : null
    },

    // Reactive state for conditional control visibility
    isMapReady,
    isRotatedOrPitched,
    isCurrentlyRotating,
    isCurrentlyZooming,

    // Instruction marker highlights (for UI interactions like hovering)
    // Delegated to marker layers service which manages marker layers
    highlightInstructionPoint: markerLayersService.highlightInstructionPoint,
    clearHighlightedInstructionPoint:
      markerLayersService.clearHighlightedInstructionPoint,

    canUseMapboxEngine,
    canUseImmersiveEngine,
    canUseResselEngine,
  }
}

export const useMapService = createSharedComposable(mapService)
