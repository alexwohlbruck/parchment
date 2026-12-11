<script setup lang="ts">
import { drawnOverlayLayer, withGroundProfiles } from '@/lib/map-elevation/over-buildings'
import { useMapStore } from '@/stores/map/map.store'
import { watch, onMounted, onUnmounted, ref, computed } from 'vue'
import { useMapService } from '@/services/map/map.service'
import { useMapToolsStore } from '@/stores/map/map-tools.store'
import { useMapTool } from '@/composables/map/useMapTool'
import { useUndoScope } from '@/composables/useUndoScope'
import { useMeasureUnits } from '@/composables/map/useMeasureUnits'
import MeasureToolPanel from './MeasureToolPanel.vue'
import MeasureReadout from './MeasureReadout.vue'
import UnitSystemToggle from './UnitSystemToggle.vue'
import MeasureDot from './MeasureDot.vue'
import MeasureExportActions from './MeasureExportActions.vue'
import MapCrosshair from '@/components/map/placement/MapCrosshair.vue'
import { Button } from '@/components/ui/button'
import { Undo2Icon } from 'lucide-vue-next'
import { useMapToolCrosshair } from '@/composables/map/useMapCrosshair'
import { pathLengthMeters, polygonAreaSquareMeters } from '@/lib/measure/measure'
import { measureCrosshairAction, nextMeasurePoints } from '@/lib/measure/measure-click'
import { measureAnnotation } from '@/lib/canvas/measurement-annotations'
import { storeToRefs } from 'pinia'
import { useThemeStore } from '@/stores/theme.store'
import type { LngLat } from '@/types/map.types'
import { useI18n } from 'vue-i18n'
import { adjustLightness } from '@/lib/color/color-convert'
import { themePrimaryHex } from '@/lib/color/theme-color'
import {
  MEASURE_FILL_SOURCE_ID,
  MEASURE_FILL_LAYER_ID,
  MEASURE_LINE_CASE_LAYER_ID,
  EMPTY_MEASURE_LINE_GEOJSON,
  EMPTY_MEASURE_FILL_GEOJSON,
  MEASURE_FILL_LAYER_SPEC,
  MEASURE_LINE_CASE_LAYER_SPEC,
  MEASURE_LINE_LAYER_SPEC,
} from '@/lib/layers/tool-layers'

const mapService = useMapService()
const mapStore = useMapStore()
const mapToolsStore = useMapToolsStore()
const themeStore = useThemeStore()
const { t } = useI18n()
const { measurePoints, isMeasureClosed, canUndo } = storeToRefs(mapToolsStore)

/** Current drag position (updates live so distance/area recompute during drag). */
const draggingState = ref<{ index: number; lngLat: LngLat } | null>(null)

/** Points to use for display: store points with dragging point overridden when dragging. */
const effectiveMeasurePoints = computed(() => {
  const pts = measurePoints.value
  const drag = draggingState.value
  if (!drag || drag.index < 0 || drag.index >= pts.length) return pts
  const out = pts.map((p, i) => (i === drag.index ? drag.lngLat : p))
  if (isMeasureClosed.value && pts.length > 0) {
    if (drag.index === 0) out[out.length - 1] = drag.lngLat
    if (drag.index === pts.length - 1) out[0] = drag.lngLat
  }
  return out
})

const {
  pushMeasureState,
  measureUndo,
  measureRedo,
  MEASURE_SOURCE_ID,
  MEASURE_LAYER_ID,
} = mapToolsStore

const { isActive, close: closeMeasure, captureClicks, releaseClicks } = useMapTool({
  id: 'measure',
  onClick: handleMapClick,
  onStyleLoad: () => {
    addMeasureLayers()
    updateMeasureLineSource()
    syncMeasureMarkers()
  },
})

const {
  system: measureUnitSystem,
  formatDistance,
  formatArea,
  cycleDistance,
  cycleArea,
} = useMeasureUnits(isActive)

/** Total path length; uses effective points so it updates mid-drag. */
const totalDistanceMeters = computed(() =>
  pathLengthMeters(effectiveMeasurePoints.value),
)

/** Enclosed area, once the path is closed. */
const areaSquareMeters = computed(() => {
  if (!isMeasureClosed.value || effectiveMeasurePoints.value.length < 3) return 0
  return polygonAreaSquareMeters(effectiveMeasurePoints.value)
})

const measuredMarks = computed(() => {
  const mark = measureAnnotation(measurePoints.value, isMeasureClosed.value)
  return mark ? [mark] : []
})

const distanceHint = computed(() => formatDistance(totalDistanceMeters.value))
const areaHint = computed(() => formatArea(areaSquareMeters.value))

function setLineSourceData(coords: number[][]) {
  const map = mapService.mapStrategy?.mapInstance
  if (!map || !map.getSource(MEASURE_SOURCE_ID)) return
  const source = map.getSource(MEASURE_SOURCE_ID) as { setData: (data: unknown) => void } | undefined
  if (!source) return
  if (coords.length >= 2) {
    source.setData(
      withGroundProfiles({
        type: 'Feature',
        properties: {},
        geometry: { type: 'LineString', coordinates: coords },
      } as GeoJSON.Feature),
    )
  } else {
    source.setData(EMPTY_MEASURE_LINE_GEOJSON)
  }
}

function setFillSourceData(ring: number[][] | null) {
  const map = mapService.mapStrategy?.mapInstance
  if (!map || !map.getSource(MEASURE_FILL_SOURCE_ID)) return
  const source = map.getSource(MEASURE_FILL_SOURCE_ID) as { setData: (data: unknown) => void } | undefined
  if (!source) return
  if (ring && ring.length >= 4) {
    source.setData({
      type: 'Feature',
      properties: {},
      geometry: { type: 'Polygon', coordinates: [ring] },
    })
  } else {
    source.setData(EMPTY_MEASURE_FILL_GEOJSON)
  }
}

function updateMeasureLineSource() {
  const coords = measurePoints.value.map(p => [p.lng, p.lat])
  if (coords.length >= 2) {
    const closed = isMeasureClosed.value && coords.length >= 3
    const ring = closed ? [...coords, coords[0]] : coords
    setLineSourceData(ring)
    setFillSourceData(closed ? ring : null)
  } else {
    setLineSourceData([])
    setFillSourceData(null)
  }
}

/** Update line (and fill when closed) during drag without changing measure state (no history push). */
function updateMeasureLineSourceWithOverride(
  draggedIndex: number,
  lngLat: LngLat,
) {
  const pts = measurePoints.value
  const coords = pts.map((p, i) => {
    if (isMeasureClosed.value) {
      if (draggedIndex === 0 && i === pts.length - 1)
        return [lngLat.lng, lngLat.lat]
      if (draggedIndex === pts.length - 1 && i === 0)
        return [lngLat.lng, lngLat.lat]
    }
    return i === draggedIndex ? [lngLat.lng, lngLat.lat] : [p.lng, p.lat]
  })
  if (coords.length >= 2) {
    const ring = isMeasureClosed.value ? [...coords, coords[0]] : coords
    setLineSourceData(ring)
    if (isMeasureClosed.value && ring.length >= 4) setFillSourceData(ring)
  }
}

/** Theme primary as hex for MapLibre (from theme store – same source as Tailwind --primary). */
function getMeasureLineColor(): string {
  return themePrimaryHex(themeStore.themePrimary)
}

/** Darker primary for line casing (derived from theme primary so it’s never green). */
function getMeasureLineCasingColor(): string {
  const primary = getMeasureLineColor()
  return adjustLightness(primary, -22)
}

function setMeasureLineColor() {
  const map = mapService.mapStrategy?.mapInstance
  if (!map || !map.getStyle()) return
  if (map.getLayer(MEASURE_LAYER_ID)) {
    map.setPaintProperty(MEASURE_LAYER_ID, 'line-color', getMeasureLineColor())
  }
  if (map.getLayer(MEASURE_LINE_CASE_LAYER_ID)) {
    map.setPaintProperty(
      MEASURE_LINE_CASE_LAYER_ID,
      'line-color',
      getMeasureLineCasingColor(),
    )
  }
  if (map.getLayer(MEASURE_FILL_LAYER_ID)) {
    map.setPaintProperty(
      MEASURE_FILL_LAYER_ID,
      'fill-color',
      getMeasureLineColor(),
    )
  }
}

function addMeasureLayers() {
  const map = mapService.mapStrategy?.mapInstance
  if (!map || !map.getStyle()) return
  if (map.getSource(MEASURE_SOURCE_ID)) return
  map.addSource(MEASURE_SOURCE_ID, {
    type: 'geojson',
    data: EMPTY_MEASURE_LINE_GEOJSON,
  })
  map.addSource(MEASURE_FILL_SOURCE_ID, {
    type: 'geojson',
    data: EMPTY_MEASURE_FILL_GEOJSON,
  })
  map.addLayer(drawnOverlayLayer({
    id: MEASURE_FILL_LAYER_ID,
    ...MEASURE_FILL_LAYER_SPEC,
    paint: {
      ...MEASURE_FILL_LAYER_SPEC.paint,
      'fill-color': getMeasureLineColor(),
    },
  }, mapStore.settings.engine))
  map.addLayer(drawnOverlayLayer({
    id: MEASURE_LINE_CASE_LAYER_ID,
    ...MEASURE_LINE_CASE_LAYER_SPEC,
    paint: {
      ...MEASURE_LINE_CASE_LAYER_SPEC.paint,
      'line-color': getMeasureLineCasingColor(),
    },
  }, mapStore.settings.engine))
  map.addLayer(drawnOverlayLayer({
    id: MEASURE_LAYER_ID,
    ...MEASURE_LINE_LAYER_SPEC,
    paint: {
      ...MEASURE_LINE_LAYER_SPEC.paint,
      'line-color': getMeasureLineColor(),
    },
  }, mapStore.settings.engine))
}

function removeMeasureLayers() {
  const map = mapService.mapStrategy?.mapInstance
  if (!map || !map.getStyle()) return
  if (map.getLayer(MEASURE_LAYER_ID)) map.removeLayer(MEASURE_LAYER_ID)
  if (map.getLayer(MEASURE_LINE_CASE_LAYER_ID))
    map.removeLayer(MEASURE_LINE_CASE_LAYER_ID)
  if (map.getLayer(MEASURE_FILL_LAYER_ID))
    map.removeLayer(MEASURE_FILL_LAYER_ID)
  if (map.getSource(MEASURE_SOURCE_ID)) map.removeSource(MEASURE_SOURCE_ID)
  if (map.getSource(MEASURE_FILL_SOURCE_ID))
    map.removeSource(MEASURE_FILL_SOURCE_ID)
}

const MEASURE_MARKER_PREFIX = 'measure-dot-'

function removeMeasureMarkers() {
  mapService.removeMarkersByPrefix?.(MEASURE_MARKER_PREFIX)
}

function syncMeasureMarkers() {
  removeMeasureMarkers()
  const pts = measurePoints.value
  // If closed loop, the last point is identical to the first, so don't render a duplicate marker for it.
  const markersToRender = isMeasureClosed.value ? pts.slice(0, -1) : pts

  markersToRender.forEach((p, i) => {
    const isFirst = i === 0
    mapService.addVueMarker(
      `${MEASURE_MARKER_PREFIX}${i}`,
      p,
      MeasureDot,
      {
        index: i,
        isFirst,
        onRemove: () => removePointAt(i),
      },
      undefined,
      {
        onDragEnd: (lngLat: LngLat) => {
          draggingState.value = null
          const next = [...measurePoints.value]
          if (i >= 0 && i < next.length) {
            next[i] = lngLat
            if (isMeasureClosed.value && i === 0) next[next.length - 1] = lngLat
            pushMeasureState(next)
          }
        },
        onDrag: (lngLat: LngLat) => {
          draggingState.value = { index: i, lngLat }
          updateMeasureLineSourceWithOverride(i, lngLat)
        },
      },
    )
  })
}

function removePointAt(index: number) {
  const points = measurePoints.value
  if (index === 0 && points.length >= 3 && !isMeasureClosed.value) {
    // Clicking first dot with 3+ points (when not closed): close the loop instead of removing
    pushMeasureState([...points, { ...points[0] }])
    return
  }

  // In a closed loop, clicking the first dot disconnects the loop by removing only the last (duplicate) point
  if (isMeasureClosed.value && index === 0) {
    pushMeasureState(points.slice(0, -1))
    return
  }

  const next = points.filter((_, i) => i !== index)
  pushMeasureState(next)
}

const {
  enabled: crosshairOn,
  target: crosshairTarget,
  thresholds: crosshairThresholds,
  container: mapContainer,
} = useMapToolCrosshair(isActive)
const project = (lngLat: LngLat) => mapService.project(lngLat)

function handleMapClick(click: { lngLat: LngLat; point: { x: number; y: number } }) {
  const next = nextMeasurePoints(
    measurePoints.value,
    click,
    project,
    isMeasureClosed.value,
    crosshairThresholds.value,
  )
  if (next) pushMeasureState(next)
}

const crosshairAction = computed(() => {
  const target = crosshairTarget.value
  return target
    ? measureCrosshairAction(measurePoints.value, target, project, crosshairThresholds.value)
    : null
})

const CROSSHAIR_LABELS = {
  add: 'measure.addPoint',
  none: 'measure.addPoint',
  close: 'library.routeBuilder.closeLoop',
  open: 'measure.openLoop',
} as const

function placeAtCrosshair() {
  const next = crosshairAction.value?.next
  if (next) pushMeasureState(next)
}

const guideFrom = computed(() => {
  const points = measurePoints.value
  if (!crosshairTarget.value || !points.length || isMeasureClosed.value) return null
  return project(points[points.length - 1])
})

const announcement = computed(() => {
  const points = measurePoints.value
  if (points.length < 2) return ''
  const closed = isMeasureClosed.value
  return closed
    ? `${t('measure.area')}, ${formatArea(polygonAreaSquareMeters(points))}`
    : `${t('measure.distance')}, ${formatDistance(pathLengthMeters(points))}`
})

useUndoScope({ undo: measureUndo, redo: measureRedo }, isActive)

watch(
  () => [isActive.value, measurePoints.value] as const,
  ([active, points]) => {
    if (!active) {
      draggingState.value = null
      releaseClicks()
      removeMeasureLayers()
      removeMeasureMarkers()
      return
    }
    captureClicks()
    addMeasureLayers()
    updateMeasureLineSource()
    syncMeasureMarkers()
  },
  { immediate: true, deep: true },
)

// Update line color when light/dark or accent theme changes
watch(
  () => themeStore.themePrimary,
  () => {
    if (isActive.value) setMeasureLineColor()
  },
)

onMounted(() => {
  if (isActive.value) {
    addMeasureLayers()
    updateMeasureLineSource()
    syncMeasureMarkers()
  }
})

onUnmounted(() => {
  removeMeasureLayers()
  removeMeasureMarkers()
})
</script>

<template>
  <MeasureToolPanel
    v-if="isActive"
    :title="t('measure.title')"
    :close-label="t('measure.close')"
    :announcement="announcement"
    @close="closeMeasure"
  >
    <template #header-actions>
      <UnitSystemToggle v-model="measureUnitSystem" />
      <Button
        v-if="crosshairOn"
        variant="ghost"
        size="icon"
        class="size-9 shrink-0"
        :aria-label="t('general.undo')"
        :disabled="!canUndo"
        @click="measureUndo"
      >
        <Undo2Icon class="size-5" />
      </Button>
    </template>
    <div v-if="measurePoints.length >= 2" class="flex flex-col gap-1.5">
      <MeasureReadout
        v-if="areaHint"
        prominent
        :label="t('measure.area')"
        :value="areaHint"
        :cycle-label="t('measure.cycleUnit')"
        @cycle="cycleArea(areaSquareMeters)"
      />
      <MeasureReadout
        :prominent="!areaHint"
        :label="t(isMeasureClosed ? 'measure.perimeter' : 'measure.distance')"
        :value="distanceHint"
        :cycle-label="t('measure.cycleUnit')"
        @cycle="cycleDistance(totalDistanceMeters)"
      />
    </div>
    <p v-else class="m-0 text-[13px] leading-[1.4] text-muted-foreground">
      {{ t('measure.empty') }}
    </p>
    <MapCrosshair
      v-if="crosshairOn"
      :container="mapContainer"
      :point="crosshairTarget?.point ?? null"
      :guide-from="guideFrom"
      :label="t(CROSSHAIR_LABELS[crosshairAction?.kind ?? 'none'])"
      :disabled="!crosshairAction?.next"
      @place="placeAtCrosshair"
    />
    <MeasureExportActions
      v-if="measurePoints.length >= 2"
      :annotations="measuredMarks"
      :name="t('measure.title')"
    />
  </MeasureToolPanel>
</template>

