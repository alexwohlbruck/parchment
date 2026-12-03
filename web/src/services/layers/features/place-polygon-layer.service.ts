/**
 * Place Polygon Layer Service
 *
 * Manages layers for displaying place geometries (polygons, multipolygons, linestrings).
 * Used to highlight selected places on the map with fill and stroke layers.
 */

import type { Layer } from '@/types/map.types'
import type { Place } from '@/types/place.types'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import {
  PLACE_POLYGON_SOURCE_ID,
  PLACE_POLYGON_FILL_LAYER_ID,
  PLACE_POLYGON_STROKE_LAYER_ID,
  PLACE_POLYGON_FILL_LAYER_CONFIG,
  PLACE_POLYGON_STROKE_LAYER_CONFIG,
  EMPTY_PLACE_POLYGON_GEOJSON,
} from '@/lib/layers/core-layers'
import { createGeometryGeoJSON } from '@/lib/place/place-geometry-geojson'
import { getPlacePolygonFillColor, getPlacePolygonStrokeColor } from '@/lib/layers/layer-colors'

export function usePlacePolygonLayerService() {
  // Store the last place so we can re-apply after layer (re-)initialization
  // (race condition on first load, or style-change resetting layers to empty)
  let pendingPlace: Partial<Place> | null = null

  // ============================================================================
  // INITIALIZATION
  // ============================================================================

  function initializePlacePolygonLayers(mapStrategy: MapStrategy) {
    if (!mapStrategy) return

    const map = mapStrategy.mapInstance

    // Clean up existing layers/source from a previous style load
    if (map.getLayer(PLACE_POLYGON_FILL_LAYER_ID)) map.removeLayer(PLACE_POLYGON_FILL_LAYER_ID)
    if (map.getLayer(PLACE_POLYGON_STROKE_LAYER_ID)) map.removeLayer(PLACE_POLYGON_STROKE_LAYER_ID)
    if (map.getSource(PLACE_POLYGON_SOURCE_ID)) map.removeSource(PLACE_POLYGON_SOURCE_ID)

    mapStrategy.addSource(PLACE_POLYGON_SOURCE_ID, {
      type: 'geojson',
      data: EMPTY_PLACE_POLYGON_GEOJSON,
    })

    // Add fill layer (background)
    const fillLayer: Layer = {
      ...PLACE_POLYGON_FILL_LAYER_CONFIG,
      id: PLACE_POLYGON_FILL_LAYER_ID,
      userId: '',
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    }
    mapStrategy.addLayer(fillLayer)

    // Add stroke layer (border)
    const strokeLayer: Layer = {
      ...PLACE_POLYGON_STROKE_LAYER_CONFIG,
      id: PLACE_POLYGON_STROKE_LAYER_ID,
      userId: '',
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    }
    mapStrategy.addLayer(strokeLayer)

    // Re-apply any pending polygon data (handles race condition & style changes)
    if (pendingPlace) {
      updatePlacePolygon(mapStrategy, pendingPlace)
    }
  }

  // ============================================================================
  // DATA UPDATES
  // ============================================================================

  function updatePlacePolygon(
    mapStrategy: MapStrategy,
    place: Partial<Place> | null,
  ) {
    if (!mapStrategy) return

    // Always remember the latest place for replay after (re-)initialization
    pendingPlace = place

    const geoJSON = place
      ? createGeometryGeoJSON(place as Place)
      : EMPTY_PLACE_POLYGON_GEOJSON
    const source = mapStrategy.mapInstance.getSource(PLACE_POLYGON_SOURCE_ID)

    if (source) {
      source.setData(geoJSON)
    }

    // Show/hide layers based on whether we have geometric data
    const hasGeometryData = Boolean(
      place &&
        place.geometry?.value &&
        ((place.geometry.value.type === 'polygon' &&
          ((place.geometry.value.rings && place.geometry.value.rings.length > 0) ||
            (place.geometry.value.nodes && place.geometry.value.nodes.length > 0))) ||
          (place.geometry.value.type === 'multipolygon' &&
            place.geometry.value.polygons &&
            place.geometry.value.polygons.length > 0) ||
          (place.geometry.value.type === 'linestring' &&
            place.geometry.value.nodes &&
            place.geometry.value.nodes.length > 0)),
    )

    // Only toggle visibility if the layers exist
    if (mapStrategy.mapInstance.getLayer(PLACE_POLYGON_FILL_LAYER_ID)) {
      mapStrategy.toggleLayerVisibility(
        PLACE_POLYGON_FILL_LAYER_ID,
        hasGeometryData,
      )
    }
    if (mapStrategy.mapInstance.getLayer(PLACE_POLYGON_STROKE_LAYER_ID)) {
      mapStrategy.toggleLayerVisibility(
        PLACE_POLYGON_STROKE_LAYER_ID,
        hasGeometryData,
      )
    }
  }

  // ============================================================================
  // THEME UPDATES
  // ============================================================================

  function updatePlacePolygonColors(mapStrategy: MapStrategy) {
    if (!mapStrategy) return

    // Check if layers exist before updating paint properties
    if (!mapStrategy.mapInstance.getLayer(PLACE_POLYGON_FILL_LAYER_ID)) {
      return
    }
    if (!mapStrategy.mapInstance.getLayer(PLACE_POLYGON_STROKE_LAYER_ID)) {
      return
    }

    // Update fill layer color
    mapStrategy.mapInstance.setPaintProperty(
      PLACE_POLYGON_FILL_LAYER_ID,
      'fill-color',
      getPlacePolygonFillColor(),
    )

    // Update stroke layer color
    mapStrategy.mapInstance.setPaintProperty(
      PLACE_POLYGON_STROKE_LAYER_ID,
      'line-color',
      getPlacePolygonStrokeColor(),
    )
  }

  return {
    initializePlacePolygonLayers,
    updatePlacePolygon,
    updatePlacePolygonColors,
  }
}
