<script setup lang="ts">
import { computed, markRaw, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  ArrowLeftIcon,
  PencilIcon,
  Share2Icon,
  Trash2Icon,
  NavigationIcon,
  ClockIcon,
  ArrowUpRightIcon,
  ArrowDownRightIcon,
  LockIcon,
  DownloadIcon,
  EllipsisIcon,
  Link2OffIcon,
} from 'lucide-vue-next'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
  TooltipProvider,
} from '@/components/ui/tooltip'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { toast } from '@/lib/toast'
import { exportRouteGpx } from '@/services/library/route-files.service'
import ElevationChart from '@/components/directions/ElevationChart.vue'
import { useRoutesService } from '@/services/library/routes.service'
import { useRouteBuilderStore } from '@/stores/library/route-builder.store'
import { useRouteBuilderService } from '@/services/library/route-builder.service'
import { useMapService } from '@/services/map/map.service'
import { useUnits } from '@/composables/useUnits'
import { AppRoute } from '@/router/app-route'
import type { Route } from '@/types/routes.types'
import { formatDurationLong } from '@/lib/time-format'
import { boundsOfPoints } from '@/lib/geo/map-bounds'
import { StatRow, type StatRowItem } from '@/components/ui/stat'
import { getModeIcon } from '@/components/directions/travel-mode-icons'
import { chartGeometry } from '@/lib/directions/chart-geometry'

const props = defineProps<{ id: string }>()

const router = useRouter()
const { t } = useI18n()
const routesService = useRoutesService()
const builderStore = useRouteBuilderStore()
const builder = useRouteBuilderService()
const mapService = useMapService()
const { formatDistance, formatElevation } = useUnits()

/** Secondary figures beside the headline distance. */
const statItems = computed<StatRowItem[]>(() => {
  const items: StatRowItem[] = [
    { icon: markRaw(ClockIcon), value: formatDurationLong(stats.value.duration) },
  ]
  if (stats.value.elevationGain)
    items.push({ icon: markRaw(ArrowUpRightIcon), value: formatElevation(stats.value.elevationGain) })
  if (stats.value.elevationLoss)
    items.push({ icon: markRaw(ArrowDownRightIcon), value: formatElevation(stats.value.elevationLoss) })
  return items
})

const route = ref<Route | null>(null)
const loading = ref(true)

const modeIcon = computed(() => getModeIcon(route.value?.mode ?? 'walking'))

const stats = computed(
  () => route.value?.body?.stats ?? {
    distance: route.value?.distance ?? 0,
    duration: route.value?.duration ?? 0,
    elevationGain: route.value?.elevationGain ?? undefined,
    elevationLoss: route.value?.elevationLoss ?? undefined,
  },
)

const chartPoints = computed(() => chartGeometry(route.value?.body?.geometry ?? [], route.value?.body?.elevation))
const hasElevation = computed(() => !!route.value?.body?.elevation?.length)
const isPrivate = computed(() => route.value?.scheme === 'user-e2ee')

function frameRoute() {
  const geom = route.value?.body?.geometry
  if (!geom || geom.length < 2) return
  const bounds = boundsOfPoints(geom.map(([lng, lat]) => ({ lat, lng })))
  if (bounds) mapService.fitBounds(bounds)
}

onMounted(async () => {
  loading.value = true
  const r = await routesService.fetchRouteById(props.id)
  route.value = r
  loading.value = false
  if (r?.body?.geometry?.length) {
    builderStore.preview({
      mode: r.mode,
      scheme: r.scheme,
      waypoints: r.body.waypoints ?? [],
      geometry: r.body.geometry,
      elevation: r.body.elevation,
      segments: r.body.segments,
      stats: r.body.stats ?? null,
      pathMode: r.body.pathMode,
    })
    frameRoute()
  }
})

onUnmounted(() => {
  builderStore.reset()
})

function back() {
  router.push({ name: AppRoute.LIBRARY_ROUTES })
}

function edit() {
  router.push({ name: 'route-builder-edit', params: { id: props.id } })
}

function goToDirections() {
  if (builder.toDirections()) {
    router.push({ name: AppRoute.DIRECTIONS })
  }
}

const isShared = computed(() => !!route.value?.publicToken)

async function share() {
  const url = await routesService.createShareLink(props.id)
  if (!url) return
  if (route.value) route.value = { ...route.value, publicToken: url.split('/').pop()!, isPublic: true }
  const copied = await navigator.clipboard.writeText(url).then(() => true, () => false)
  if (copied) toast.success(t('library.routeDetail.linkCopied'))
  else toast.info(url)
}

async function stopSharing() {
  if (!(await routesService.revokeShareLink(props.id))) return
  if (route.value) route.value = { ...route.value, publicToken: null, isPublic: false }
  toast.success(t('library.routeDetail.linkOff'))
}

function exportGpx() {
  const r = route.value
  if (!r?.body) return
  void exportRouteGpx({
    name: routesService.getRouteDisplayName(r),
    description: r.description,
    mode: r.mode,
    body: r.body,
  })
}

async function remove() {
  const ok = await routesService.deleteRoute(props.id)
  if (ok) back()
}
</script>

<template>
  <PanelLayout>
    <div v-if="loading" class="flex items-center justify-center py-20">
      <Spinner />
    </div>

    <template v-else-if="route">
      <div class="flex items-center gap-2 mb-3">
        <Button variant="ghost" size="icon" :aria-label="t('general.back')" @click="back">
          <ArrowLeftIcon class="size-4" />
        </Button>
        <component :is="modeIcon" class="size-5 text-cobalt-600" />
        <h1 class="text-xl font-semibold truncate flex-1">
          {{ routesService.getRouteDisplayName(route) }}
        </h1>
        <LockIcon v-if="isPrivate" class="size-4 text-muted-foreground" />
      </div>

      <p
        v-if="route.description"
        class="text-sm text-muted-foreground mb-3"
      >
        {{ route.description }}
      </p>

      <!-- Stats -->
      <div class="rounded-lg border p-3 mb-3">
        <StatRow :lead="formatDistance(stats.distance)" :items="statItems" />
        <div v-if="hasElevation" class="mt-3">
          <ElevationChart
            :segment-index="0"
            :geometry="chartPoints"
            :mode="route.mode"
            :total-elevation-gain="stats.elevationGain"
            :total-elevation-loss="stats.elevationLoss"
          />
        </div>
      </div>

      <!-- Primary actions -->
      <div class="flex gap-2 mb-2">
        <TooltipProvider>
          <Tooltip>
            <TooltipTrigger as-child>
              <Button class="flex-1" disabled>
                <NavigationIcon class="size-4" /> Start
              </Button>
            </TooltipTrigger>
            <TooltipContent>
              Turn-by-turn navigation is coming soon
            </TooltipContent>
          </Tooltip>
        </TooltipProvider>
        <Button variant="outline" class="flex-1" @click="goToDirections">
          Directions
        </Button>
      </div>

      <!-- Secondary actions -->
      <div class="flex items-center gap-1">
        <Button variant="ghost" size="sm" class="gap-1.5" @click="edit">
          <PencilIcon class="size-4" /> {{ t('general.edit') }}
        </Button>
        <Button
          v-if="!isPrivate"
          variant="ghost"
          size="sm"
          class="gap-1.5"
          @click="share"
        >
          <Share2Icon class="size-4" /> {{ isShared ? t('library.routeDetail.copyLink') : t('general.share') }}
        </Button>
        <Button
          variant="ghost"
          size="sm"
          class="gap-1.5"
          :disabled="!route.body?.geometry?.length"
          @click="exportGpx"
        >
          <DownloadIcon class="size-4" /> {{ t('library.routeDetail.gpx') }}
        </Button>
        <div class="flex-1" />
        <DropdownMenu>
          <DropdownMenuTrigger as-child>
            <Button variant="ghost" size="icon" :aria-label="t('general.more')">
              <EllipsisIcon class="size-4" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end">
            <DropdownMenuItem v-if="isShared" @click="stopSharing">
              <Link2OffIcon /> {{ t('library.routeDetail.turnOffLink') }}
            </DropdownMenuItem>
            <DropdownMenuItem class="text-destructive" @click="remove">
              <Trash2Icon /> {{ t('library.routeDetail.deleteRoute') }}
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
    </template>

    <div v-else class="text-center text-muted-foreground py-20">
      Route not found
    </div>
  </PanelLayout>
</template>
