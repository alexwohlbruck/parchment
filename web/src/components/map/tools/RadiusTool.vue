<script setup lang="ts">
import { watch, onMounted, onUnmounted, ref, computed } from 'vue'
import * as turf from '@turf/turf'
import { useMapService } from '@/services/map/map.service'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { useMapTool } from '@/composables/map/useMapTool'
import { useAreaLayer } from '@/composables/map/useAreaLayer'
import { useMeasureUnits } from '@/composables/map/useMeasureUnits'
import MeasureToolPanel from './MeasureToolPanel.vue'
import MeasureReadout from './MeasureReadout.vue'
import UnitSystemToggle from './UnitSystemToggle.vue'
import MeasureDot from './MeasureDot.vue'
import MeasureExportActions from './MeasureExportActions.vue'
import MapCrosshair from '@/components/map/placement/MapCrosshair.vue'
import { useMapToolCrosshair } from '@/composables/map/useMapCrosshair'
import { haversineMeters } from '@/lib/geo/geo-line'
import {
  circleCircumferenceMeters,
  circleAreaSquareMeters,
} from '@/lib/measure/measure'
import { radiusAnnotation } from '@/lib/canvas/measurement-annotations'
import { storeToRefs } from 'pinia'
import type { LngLat } from '@/types/map.types'
import { useI18n } from 'vue-i18n'
import {
  RADIUS_SOURCE_ID,
  RADIUS_FILL_LAYER_ID,
  RADIUS_LINE_LAYER_ID,
  EMPTY_RADIUS_GEOJSON,
  RADIUS_FILL_LAYER_SPEC,
  RADIUS_LINE_LAYER_SPEC,
} from '@/lib/layers/tool-layers'

const mapService = useMapService()
const mapToolsStore = useMapToolsStore()
const { t } = useI18n()
const { radiusCenter, radiusEdgePoint, radiusMeters, radiusConfirmed } =
  storeToRefs(mapToolsStore)
const {
  setRadiusCenter,
  setRadiusEdgePoint,
  setRadiusMeters,
  confirmRadius,
  clearRadius,
} = mapToolsStore

const RADIUS_CENTER_MARKER_ID = 'radius-center-dot'
const RADIUS_EDGE_MARKER_ID = 'radius-edge-dot'

/** Skip syncRadiusMarkers during drag so we don't remove/re-add the marker being dragged. */
const isDraggingCenter = ref(false)
const isDraggingEdge = ref(false)

const { isActive, close: closeRadius, captureClicks, releaseClicks } = useMapTool({
  id: 'radius',
  onClick: handleMapClick,
  onStyleLoad: syncRadiusMarkers,
})

const {
  system: radiusUnitSystem,
  formatDistance,
  formatArea,
  cycleDistance,
  cycleArea,
} = useMeasureUnits(isActive)

const circumferenceMeters = computed(() =>
  circleCircumferenceMeters(radiusMeters.value),
)
const areaSquareMeters = computed(() => circleAreaSquareMeters(radiusMeters.value))

const radiusMarks = computed(() => {
  const mark = radiusAnnotation(radiusCenter.value, radiusMeters.value)
  return mark ? [mark] : []
})

const {
  enabled: crosshairOn,
  target: crosshairTarget,
  container: mapContainer,
} = useMapToolCrosshair(isActive)

function metersFromCenter(lngLat: LngLat): number {
  const center = radiusCenter.value
  return center ? haversineMeters(center.lat, center.lng, lngLat.lat, lngLat.lng) : 0
}

watch(crosshairTarget, target => {
  if (target && crosshairOn.value && radiusCenter.value && !radiusConfirmed.value) {
    setRadiusMeters(metersFromCenter(target.lngLat))
  }
})

function placeAtCrosshair() {
  const target = crosshairTarget.value
  if (target) handleMapClick(target)
}

const radiusHint = computed(() => formatDistance(radiusMeters.value))
const announcement = computed(() =>
  radiusConfirmed.value ? `${t('radius.radius')}, ${radiusHint.value}` : '',
)
const circumferenceHint = computed(() => formatDistance(circumferenceMeters.value))
const areaHint = computed(() => formatArea(areaSquareMeters.value))

function radiusCircle(): GeoJSON.Feature {
  const center = radiusCenter.value
  const radius = radiusMeters.value
  if (!center || radius <= 0) return EMPTY_RADIUS_GEOJSON
  const circle = turf.circle([center.lng, center.lat], radius, {
    units: 'meters',
    steps: 64,
  })
  return circle.geometry.coordinates[0].length >= 3 ? circle : EMPTY_RADIUS_GEOJSON
}

useAreaLayer(
  { source: RADIUS_SOURCE_ID, fill: RADIUS_FILL_LAYER_ID, line: RADIUS_LINE_LAYER_ID },
  () => isActive.value,
  radiusCircle,
  { fill: RADIUS_FILL_LAYER_SPEC.paint, line: RADIUS_LINE_LAYER_SPEC.paint },
)

function removeRadiusMarkers() {
  mapService.removeMarker?.(RADIUS_CENTER_MARKER_ID)
  mapService.removeMarker?.(RADIUS_EDGE_MARKER_ID)
}

function syncRadiusMarkers() {
  removeRadiusMarkers()
  const center = radiusCenter.value
  if (!center) return
  const confirmed = radiusConfirmed.value
  const edge = radiusEdgePoint.value
  const centerDragOptions =
    confirmed && edge
      ? {
          onDrag: (newLngLat: LngLat) => {
            isDraggingCenter.value = true
            const prev = radiusCenter.value
            const prevEdge = radiusEdgePoint.value
            if (!prev || !prevEdge) return
            const delta = {
              lng: newLngLat.lng - prev.lng,
              lat: newLngLat.lat - prev.lat,
            }
            const newEdge = {
              lng: prevEdge.lng + delta.lng,
              lat: prevEdge.lat + delta.lat,
            }
            setRadiusCenter(newLngLat)
            setRadiusEdgePoint(newEdge)
            // Move edge marker in place so it follows the circle (avoids duplicate "left behind" dot)
            mapService.setMarkerLngLat?.(RADIUS_EDGE_MARKER_ID, newEdge)
          },
          onDragEnd: (newLngLat: LngLat) => {
            const prev = radiusCenter.value
            const prevEdge = radiusEdgePoint.value
            if (!prev || !prevEdge) return
            const delta = {
              lng: newLngLat.lng - prev.lng,
              lat: newLngLat.lat - prev.lat,
            }
            setRadiusCenter(newLngLat)
            setRadiusEdgePoint({
              lng: prevEdge.lng + delta.lng,
              lat: prevEdge.lat + delta.lat,
            })
            isDraggingCenter.value = false
            // Don't sync here: watch will run on store change and sync once (avoids duplicate center/edge)
          },
        }
      : undefined
  mapService.addVueMarker(
    RADIUS_CENTER_MARKER_ID,
    center,
    MeasureDot,
    {
      index: 0,
      isFirst: true,
      onRemove: () => {
        clearRadius()
      },
    },
    undefined,
    centerDragOptions,
  )
  if (confirmed && edge) {
    mapService.addVueMarker(
      RADIUS_EDGE_MARKER_ID,
      edge,
      MeasureDot,
      {
        index: 1,
        isFirst: false,
        onRemove: () => {},
      },
      undefined,
      {
        onDrag: (newLngLat: LngLat) => {
          isDraggingEdge.value = true
          setRadiusEdgePoint(newLngLat)
          const c = radiusCenter.value
          if (c) setRadiusMeters(haversineMeters(c.lat, c.lng, newLngLat.lat, newLngLat.lng))
        },
        onDragEnd: (newLngLat: LngLat) => {
          setRadiusEdgePoint(newLngLat)
          const c = radiusCenter.value
          if (c) setRadiusMeters(haversineMeters(c.lat, c.lng, newLngLat.lat, newLngLat.lng))
          isDraggingEdge.value = false
          // Don't sync here: watch will run on store change and sync once (avoids duplicate center)
        },
      },
    )
  }
}

let mouseMoveHandler: ((e: { lngLat: LngLat }) => void) | null = null

function handleMapClick(data: { lngLat: LngLat }) {
  if (!radiusCenter.value) {
    setRadiusCenter(data.lngLat)
    return
  }
  if (radiusConfirmed.value) return
  setRadiusEdgePoint(data.lngLat)
  setRadiusMeters(metersFromCenter(data.lngLat))
  confirmRadius()
}

function setupMouseMove() {
  const map = mapService.mapStrategy?.mapInstance
  if (!map || mouseMoveHandler) return
  mouseMoveHandler = (e: { lngLat: LngLat }) => {
    if (!radiusCenter.value || radiusConfirmed.value || crosshairOn.value) return
    setRadiusMeters(metersFromCenter(e.lngLat))
  }
  ;(map as { on: (ev: string, fn: (e: { lngLat: LngLat }) => void) => void }).on(
    'mousemove',
    mouseMoveHandler,
  )
}

function teardownMouseMove() {
  const map = mapService.mapStrategy?.mapInstance as
    | { off: (ev: string, fn: (e: { lngLat: LngLat }) => void) => void }
    | undefined
  if (!map || !mouseMoveHandler) return
  map.off('mousemove', mouseMoveHandler)
  mouseMoveHandler = null
}

watch(
  () =>
    [
      isActive.value,
      radiusCenter.value,
      radiusEdgePoint.value,
      radiusMeters.value,
      radiusConfirmed.value,
    ] as const,
  ([active, center, edgePoint]) => {
    if (!active) {
      releaseClicks()
      teardownMouseMove()
      removeRadiusMarkers()
      return
    }
    captureClicks()
    if (center) {
      if (!isDraggingCenter.value && !isDraggingEdge.value) {
        syncRadiusMarkers()
      }
      if (!edgePoint) {
        setupMouseMove()
      } else {
        teardownMouseMove()
      }
    } else {
      teardownMouseMove()
      removeRadiusMarkers()
    }
  },
  { immediate: true, deep: true },
)

onMounted(() => {
  if (isActive.value && radiusCenter.value) syncRadiusMarkers()
})

onUnmounted(() => {
  teardownMouseMove()
  removeRadiusMarkers()
})
</script>

<template>
  <MeasureToolPanel
    v-if="isActive"
    :title="t('measure.circle')"
    :close-label="t('radius.close')"
    :announcement="announcement"
    @close="closeRadius"
  >
    <template #header-actions>
      <UnitSystemToggle v-model="radiusUnitSystem" />
    </template>
    <div v-if="radiusCenter && radiusMeters > 0" class="flex flex-col gap-1.5">
      <MeasureReadout
        prominent
        :label="t('radius.radius')"
        :value="radiusHint"
        :cycle-label="t('measure.cycleUnit')"
        @cycle="cycleDistance(radiusMeters)"
      />
      <MeasureReadout
        :label="t('radius.circumference')"
        :value="circumferenceHint"
        :cycle-label="t('measure.cycleUnit')"
        @cycle="cycleDistance(circumferenceMeters)"
      />
      <MeasureReadout
        v-if="areaHint"
        :label="t('measure.area')"
        :value="areaHint"
        :cycle-label="t('measure.cycleUnit')"
        @cycle="cycleArea(areaSquareMeters)"
      />
    </div>
    <p v-else class="m-0 text-[13px] leading-[1.4] text-muted-foreground">
      {{ radiusCenter ? t('radius.clickToConfirm') : t('radius.empty') }}
    </p>
    <MapCrosshair
      v-if="crosshairOn && !radiusConfirmed"
      :container="mapContainer"
      :point="crosshairTarget?.point ?? null"
      :label="t(radiusCenter ? 'radius.setRadius' : 'radius.setCenter')"
      :disabled="!crosshairTarget || (!!radiusCenter && radiusMeters <= 0)"
      @place="placeAtCrosshair"
    />
    <MeasureExportActions
      v-if="radiusCenter && radiusMeters > 0"
      :annotations="radiusMarks"
      :name="t('measure.circle')"
    />
  </MeasureToolPanel>
</template>

