<script setup lang="ts">
/**
 * A route someone shared by link, read-only and reachable signed out. It draws
 * through the builder's read-only preview, so the line looks as it does for
 * the owner.
 */
import { computed, markRaw, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ArrowDownRightIcon, ArrowUpRightIcon, ClockIcon, DownloadIcon, LinkIcon } from 'lucide-vue-next'
import DetailPanelLayout from '@/components/sheet/layouts/DetailPanelLayout.vue'
import ElevationChart from '@/components/directions/ElevationChart.vue'
import { Button } from '@/components/ui/button'
import { EmptyState } from '@/components/ui/empty-state'
import { Spinner } from '@/components/ui/spinner'
import { StatRow, type StatRowItem } from '@/components/ui/stat'
import { getModeIcon } from '@/components/directions/travel-mode-icons'
import { useRoutesService } from '@/services/library/routes.service'
import { useRouteBuilderStore } from '@/stores/library/route-builder.store'
import { useRouteBuilderService } from '@/services/library/route-builder.service'
import { exportRouteGpx } from '@/services/library/route-files.service'
import { useMapService } from '@/services/map/map.service'
import { useUnits } from '@/composables/useUnits'
import { boundsOfPoints } from '@/lib/geo/map-bounds'
import { chartGeometry } from '@/lib/directions/chart-geometry'
import { formatDurationLong } from '@/lib/time-format'
import { AppRoute } from '@/router/app-route'
import type { Route } from '@/types/routes.types'

const props = defineProps<{ token: string }>()

const router = useRouter()
const { t } = useI18n()
const routesService = useRoutesService()
const builderStore = useRouteBuilderStore()
const builder = useRouteBuilderService()
const mapService = useMapService()
const { formatDistance, formatElevation } = useUnits()

const route = ref<Route | null>(null)
const loading = ref(true)

const title = computed(() =>
  route.value?.name || t(`library.publicRoute.title.${route.value?.mode ?? 'walking'}`),
)
const modeIcon = computed(() => getModeIcon(route.value?.mode ?? 'walking'))
const stats = computed(() => route.value?.body?.stats)
const statItems = computed<StatRowItem[]>(() => {
  const s = stats.value
  if (!s) return []
  const items: StatRowItem[] = [{ icon: markRaw(ClockIcon), value: formatDurationLong(s.duration) }]
  if (s.elevationGain) items.push({ icon: markRaw(ArrowUpRightIcon), value: formatElevation(s.elevationGain) })
  if (s.elevationLoss) items.push({ icon: markRaw(ArrowDownRightIcon), value: formatElevation(s.elevationLoss) })
  return items
})
const chartPoints = computed(() =>
  chartGeometry(route.value?.body?.geometry ?? [], route.value?.body?.elevation),
)

;(async () => {
  const r = await routesService.fetchPublicRoute(props.token)
  route.value = r
  loading.value = false
  const body = r?.body
  if (!r || !body?.geometry?.length) return
  builderStore.preview({
    mode: r.mode,
    scheme: r.scheme,
    waypoints: body.waypoints ?? [],
    geometry: body.geometry,
    elevation: body.elevation,
    segments: body.segments,
    stats: body.stats ?? null,
    pathMode: body.pathMode,
  })
  const bounds = boundsOfPoints(body.geometry.map(([lng, lat]) => ({ lat, lng })))
  if (bounds) mapService.fitBounds(bounds)
})()

onUnmounted(() => builderStore.reset())

function goToDirections() {
  if (builder.toDirections()) router.push({ name: AppRoute.DIRECTIONS })
}

function exportGpx() {
  const r = route.value
  if (r?.body) void exportRouteGpx({ name: title.value, mode: r.mode, body: r.body })
}
</script>

<template>
  <DetailPanelLayout>
    <template #title>
      <div class="flex items-center gap-2 min-w-0">
        <component :is="modeIcon" v-if="route" class="size-5 shrink-0 text-cobalt-600" />
        <p class="text-lg font-semibold truncate">{{ route ? title : t('library.publicRoute.shared') }}</p>
      </div>
    </template>

    <div v-if="loading" class="py-12 flex justify-center">
      <Spinner />
    </div>

    <div v-else-if="!route?.body" class="py-12">
      <EmptyState
        :icon="LinkIcon"
        :title="t('library.publicRoute.gone.title')"
        :description="t('library.publicRoute.gone.description')"
      />
    </div>

    <div v-else class="space-y-3">
      <div v-if="stats" class="rounded-lg border p-3">
        <StatRow :lead="formatDistance(stats.distance)" :items="statItems" />
        <div v-if="route.body.elevation?.length" class="mt-3">
          <ElevationChart
            :segment-index="0"
            :geometry="chartPoints"
            :mode="route.mode"
            :total-elevation-gain="stats.elevationGain"
            :total-elevation-loss="stats.elevationLoss"
          />
        </div>
      </div>
      <div class="flex gap-2">
        <Button class="flex-1" @click="goToDirections">{{ t('library.publicRoute.directions') }}</Button>
        <Button variant="outline" class="flex-1 gap-1.5" @click="exportGpx">
          <DownloadIcon class="size-4" /> {{ t('library.routeDetail.gpx') }}
        </Button>
      </div>
    </div>
  </DetailPanelLayout>
</template>
