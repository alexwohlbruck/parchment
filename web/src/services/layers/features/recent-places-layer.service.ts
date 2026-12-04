/** Places the user recently opened, as markers they can tap to get back to. */

import { computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { AppRoute } from '@/router/app-route'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'
import type { Layer } from '@/types/map.types'
import type { ExternalIds } from '@/lib/library/external-ids'
import { usePlaceService } from '@/services/place/place.service'
import { useAuthStore } from '@/stores/auth.store'
import { useRecentsStore } from '@/stores/recents.store'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useEncryptedPointsStore } from '@/stores/library/private-points.store'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useThemeStore } from '@/stores/theme.store'
import { useCategoryPaletteStore } from '@/stores/place/category-palette.store'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { ensureMarkerImage, markerImageId, type PlaceMark } from '@/lib/map-marker'
import { poiBadgeColors } from '@/lib/map-style/tokens'
import { ensurePoiBadge, spriteLoaded } from '@/lib/map-style/badge-art'
import { getPlaceRoute } from '@/lib/place/place-route'
import { mapPoiClickPolicy } from '@/lib/map/interaction/map-poi-interaction'
import { basemapPoiLook, type BasemapPoiLook } from '@/lib/map/style/basemap-poi-look'
import {
  RECENT_PLACES_TOGGLE_ID,
  buildRecentPlacesGeoJSON,
  recentPlaceIcon,
  recentPlaceMarkerSpec,
  selectRecentPlaceMarkers,
  type DrawableRecentPlace,
} from '@/lib/recents/recent-place-markers'
import {
  RECENT_PLACES_SOURCE_ID,
  RECENT_PLACES_LAYER_ID,
  RECENT_PLACES_LAYER_CONFIG,
  RECENT_PLACES_OWN_LAYOUT,
  recentPlacesPaint,
} from '@/lib/layers/core-layers'
import { POINT_SOURCE_MAXZOOM } from '@/lib/map/style/point-source'

function isPlaceRoute(name: unknown): boolean {
  return [
    AppRoute.PLACE,
    AppRoute.PLACE_PROVIDER,
    AppRoute.PLACE_LOCATION,
    AppRoute.PLACE_COORDS,
  ].includes(name as AppRoute)
}

function toLayer(
  config: Omit<Layer, 'id' | 'userId' | 'createdAt' | 'updatedAt'>,
): Layer {
  return {
    ...config,
    id: config.configuration.id,
    userId: '',
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
    visible: false,
  } as Layer
}

export function useRecentPlacesLayerService() {
  const router = useRouter()
  const { currentPlace } = usePlaceService()

  let reactivityInitialized = false
  let boundMap: any = null
  /** Held in a slot rather than captured: an engine switch replaces the strategy. */
  let activeStrategy: MapStrategy | null = null
  let placesById = new Map<string, DrawableRecentPlace>()
  /** The basemap POI look this style's layer was built from. */
  let look: BasemapPoiLook | null = null
  let dataGeneration = 0

  const enabled = computed(
    () =>
      !!useAuthStore().me &&
      (useLayersStore().getLayerVisibilityOverride(RECENT_PLACES_TOGGLE_ID) ?? true),
  )

  const selectedId = computed(() =>
    isPlaceRoute(router.currentRoute.value.name)
      ? (currentPlace.value?.id ?? null)
      : null,
  )

  const savedIds = computed<ExternalIds[]>(() => [
    ...useBookmarksStore().bookmarks.map(b => b.externalIds ?? {}),
    ...Object.values(useEncryptedPointsStore().pointsByCollection)
      .flat()
      .map(p => p.externalIds ?? {}),
  ])

  const places = computed<DrawableRecentPlace[]>(() =>
    enabled.value
      ? selectRecentPlaceMarkers({
          entries: useRecentsStore().places,
          saved: savedIds.value,
          selectedId: selectedId.value,
        })
      : [],
  )

  /** Basemap badges where the style composites them, the app's own markers elsewhere. */
  async function markPlaces(map: any, drawn: DrawableRecentPlace[]): Promise<PlaceMark[]> {
    const isDark = useThemeStore().isDark
    const palette = useCategoryPaletteStore()

    if (look?.badges) {
      const categoryColors = palette.categoryColors(isDark)
      return Promise.all(
        drawn.map(async place => {
          const colors = poiBadgeColors(place.category ?? 'default', isDark ? 'dark' : 'light', categoryColors)
          return { image: await ensurePoiBadge(map, recentPlaceIcon(place), colors), ink: colors.ink }
        }),
      )
    }

    const categoryColor = (category: string) => palette.getCategoryColor(category, isDark)
    return Promise.all(
      drawn.map(async place => {
        const spec = recentPlaceMarkerSpec(place, categoryColor, isDark)
        await ensureMarkerImage(map, spec)
        return { image: markerImageId(spec), ink: spec.paint.ink }
      }),
    )
  }

  async function updateData(mapStrategy: MapStrategy) {
    const map = mapStrategy.mapInstance
    const generation = ++dataGeneration
    const drawn = places.value
    if (look?.badges && !spriteLoaded(map)) {
      map.once('idle', () => {
        if (generation === dataGeneration && activeStrategy === mapStrategy) void updateData(mapStrategy)
      })
      return
    }
    // Images are registered before the data names them; a badge is composited
    // only when MapLibre first asks for it, and it asks once.
    const marks = await markPlaces(map, drawn)
    if (generation !== dataGeneration || activeStrategy !== mapStrategy) return

    placesById = new Map(drawn.map(p => [p.id, p]))
    const source = map.getSource(RECENT_PLACES_SOURCE_ID)
    if (source) {
      ;(source as any).setData(buildRecentPlacesGeoJSON(drawn, marks))
    }
    if (map.getLayer(RECENT_PLACES_LAYER_ID)) {
      mapStrategy.toggleLayerVisibility(RECENT_PLACES_LAYER_ID, drawn.length > 0)
    }
  }

  function onMouseEnter() {
    if (!useMapToolsStore().rawClickCapture && mapPoiClickPolicy.enabled) {
      boundMap.getCanvas().style.cursor = 'pointer'
    }
  }

  function onMouseLeave() {
    if (!useMapToolsStore().rawClickCapture) boundMap.getCanvas().style.cursor = ''
  }

  function onClick(e: any) {
    const mapTools = useMapToolsStore()
    if (mapTools.activeTool === 'measure' || mapTools.rawClickCapture) return
    const place = placesById.get(e.features?.[0]?.properties?.id)
    if (!place || !activeStrategy) return
    if (activeStrategy.dispatchPoiClick(e, () => router.push(getPlaceRoute(place.id)))) {
      e.originalEvent?.stopPropagation?.()
    }
  }

  function bindInteraction(map: any) {
    map.on('mouseenter', RECENT_PLACES_LAYER_ID, onMouseEnter)
    map.on('mouseleave', RECENT_PLACES_LAYER_ID, onMouseLeave)
    map.on('click', RECENT_PLACES_LAYER_ID, onClick)
    boundMap = map
  }

  function unbindInteraction() {
    if (!boundMap) return
    boundMap.off('mouseenter', RECENT_PLACES_LAYER_ID, onMouseEnter)
    boundMap.off('mouseleave', RECENT_PLACES_LAYER_ID, onMouseLeave)
    boundMap.off('click', RECENT_PLACES_LAYER_ID, onClick)
    boundMap = null
  }

  function recentPlacesLayer() {
    const layer = toLayer(RECENT_PLACES_LAYER_CONFIG)
    layer.configuration = {
      ...layer.configuration,
      layout: { ...(look?.layout ?? layer.configuration.layout), ...RECENT_PLACES_OWN_LAYOUT },
      paint: { ...recentPlacesPaint(useThemeStore().isDark), ...look?.paint },
    }
    return layer
  }

  /** Follows a basemap repainted in place, whose look the layer borrows. */
  function restyleRecentPlacesLayer(mapStrategy: MapStrategy) {
    const map = mapStrategy.mapInstance
    if (!map.getLayer(RECENT_PLACES_LAYER_ID)) return
    look = basemapPoiLook(map.getStyle()?.layers ?? [])
    mapStrategy.restyleLayer(recentPlacesLayer())
    void updateData(mapStrategy)
  }

  /** Idempotent; called on every `style.load`, which drops sources, layers and images. */
  function initializeRecentPlacesLayer(mapStrategy: MapStrategy) {
    if (!mapStrategy) return
    const map = mapStrategy.mapInstance

    if (!map.getSource(RECENT_PLACES_SOURCE_ID)) {
      map.addSource(RECENT_PLACES_SOURCE_ID, {
        type: 'geojson',
        maxzoom: POINT_SOURCE_MAXZOOM,
        data: { type: 'FeatureCollection', features: [] },
      } as any)
    }

    if (!map.getLayer(RECENT_PLACES_LAYER_ID)) {
      look = basemapPoiLook(map.getStyle()?.layers ?? [])
      mapStrategy.addLayer(recentPlacesLayer())
    }

    if (boundMap !== map) {
      unbindInteraction()
      bindInteraction(map)
    }

    activeStrategy = mapStrategy
    initializeReactivity()
    void updateData(mapStrategy)
  }

  function initializeReactivity() {
    if (reactivityInitialized) return
    reactivityInitialized = true

    watch(
      () => [places.value, useThemeStore().isDark, useCategoryPaletteStore().palette],
      () => {
        if (activeStrategy) void updateData(activeStrategy)
      },
    )
  }

  /** Teardown for map destruction, not for restyles. */
  function removeRecentPlacesLayer(mapStrategy: MapStrategy) {
    if (!mapStrategy) return
    unbindInteraction()
    mapStrategy.removeLayer(RECENT_PLACES_LAYER_ID)
    mapStrategy.removeSource(RECENT_PLACES_SOURCE_ID)
    activeStrategy = null
    placesById = new Map()
  }

  return {
    initializeRecentPlacesLayer,
    restyleRecentPlacesLayer,
    removeRecentPlacesLayer,
  }
}
