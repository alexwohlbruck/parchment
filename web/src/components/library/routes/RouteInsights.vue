<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import ElevationChart, { type ChartBand } from '@/components/directions/ElevationChart.vue'
import RouteProfileStats from './RouteProfileStats.vue'
import RouteClimbList from './RouteClimbList.vue'
import RouteCueSheet from './RouteCueSheet.vue'
import { useRouteInsightsLayer } from '@/composables/library/useRouteInsightsLayer'
import { useMapService } from '@/services/map/map.service'
import { chartGeometry } from '@/lib/directions/chart-geometry'
import { edgesForProfile, elevationProfile } from '@/lib/directions/elevation-profile'
import { detectClimbs } from '@/lib/directions/climbs'
import {
  cumulativeDistances,
  pointAlong,
  routeCues,
  routeEdges,
  sliceAlong,
  type LngLatPair,
} from '@/lib/directions/route-track'
import { routeGradientStops } from '@/lib/directions/route-gradient'
import type { RouteProfileType } from '@/lib/directions/route-profile-colors'
import { getTravelModeColor } from '@/lib/directions/travel-mode-colors'
import { boundsOfPoints } from '@/lib/geo/map-bounds'
import type { RouteCue, RouteMode, RouteSegment } from '@/types/routes.types'

const props = defineProps<{
  geometry: LngLatPair[]
  elevation?: number[]
  segments?: RouteSegment[]
  mode: RouteMode
}>()

const mapService = useMapService()

const distances = computed(() => cumulativeDistances(props.geometry))
const total = computed(() => distances.value.at(-1) ?? 0)
const chartPoints = computed(() => chartGeometry(props.geometry, props.elevation))
const profile = computed(() => (props.elevation?.length ? elevationProfile(chartPoints.value) : []))
const edges = computed(() => routeEdges(props.segments ?? [], distances.value))
const cues = computed(() => routeCues(props.segments ?? [], distances.value))
const climbs = computed(() => detectClimbs(profile.value))

const climbBands = computed<ChartBand[]>(() =>
  climbs.value.map(climb => ({ ...climb, label: climb.category ?? undefined })),
)

const activeProfile = ref<RouteProfileType | null>(null)
const hoverDistance = ref<number | null>(null)
const pinnedPoint = shallowRef<LngLatPair | null>(null)
const selectedClimb = ref<number | null>(null)

watch(climbs, () => (selectedClimb.value = null))
watch(() => props.geometry, () => (pinnedPoint.value = null))

const color = computed(() => getTravelModeColor(props.mode))

useRouteInsightsLayer({
  geometry: () => props.geometry,
  color: () => color.value,
  gradient: () => {
    if (!activeProfile.value) return null
    const colored = edgesForProfile(activeProfile.value, edges.value, profile.value)
    if (!colored.length || total.value === 0) return null
    return routeGradientStops(colored, total.value, activeProfile.value, color.value, false)
  },
  highlight: () => {
    const climb = selectedClimb.value === null ? null : climbs.value[selectedClimb.value]
    return climb ? sliceAlong(props.geometry, distances.value, climb.startDistance, climb.endDistance) : null
  },
  hoverPoint: () =>
    hoverDistance.value === null
      ? pinnedPoint.value
      : pointAlong(props.geometry, distances.value, hoverDistance.value),
})

function selectClimb(index: number) {
  selectedClimb.value = selectedClimb.value === index ? null : index
  const climb = selectedClimb.value === null ? null : climbs.value[selectedClimb.value]
  if (!climb) return
  const stretch = sliceAlong(props.geometry, distances.value, climb.startDistance, climb.endDistance)
  const bounds = boundsOfPoints(stretch.map(([lng, lat]) => ({ lat, lng })))
  if (bounds) mapService.fitBounds(bounds)
}

function showCue(cue: RouteCue) {
  pinnedPoint.value = cue.coordinate
  mapService.flyTo({ center: cue.coordinate, zoom: 17 })
}
</script>

<template>
  <div class="space-y-4">
    <ElevationChart
      :segment-index="0"
      :geometry="chartPoints"
      :mode="mode"
      :edge-segments="edges"
      default-profile="incline"
      :bands="climbBands"
      :highlighted-band="selectedClimb"
      @update:route-profile="(_, profile) => (activeProfile = profile)"
      @hover="(distance) => (hoverDistance = distance)"
    />
    <RouteProfileStats :profile="profile" :edges="edges" :total="total" />
    <RouteClimbList
      v-if="climbs.length"
      :climbs="climbs"
      :selected="selectedClimb"
      @select="selectClimb"
    />
    <RouteCueSheet v-if="cues.length" :cues="cues" @select="showCue" />
  </div>
</template>
