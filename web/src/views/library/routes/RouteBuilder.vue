<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue'
import { useRouter, onBeforeRouteLeave } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { storeToRefs } from 'pinia'
import {
  FootprintsIcon,
  BikeIcon,
  CarFrontIcon,
  ArrowLeftRightIcon,
  RepeatIcon,
  Undo2Icon,
  Redo2Icon,
  RouteIcon,
  Trash2Icon,
  CornerUpLeftIcon,
  XIcon,
  ArrowUpRightIcon,
  ArrowDownRightIcon,
  ClockIcon,
  MountainIcon,
  IterationCcwIcon,
  EllipsisIcon,
  DownloadIcon,
  SquareIcon,
} from 'lucide-vue-next'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import { Button } from '@/components/ui/button'
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs'
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import { Switch } from '@/components/ui/switch'
import { Chip, type ChipOption } from '@/components/ui/chip'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
  TooltipProvider,
} from '@/components/ui/tooltip'
import RouteInsights from '@/components/library/routes/RouteInsights.vue'
import { useRouteBuilderStore } from '@/stores/library/route-builder.store'
import { useRouteBuilderService } from '@/services/library/route-builder.service'
import { useRoutesService } from '@/services/library/routes.service'
import { useMapListener } from '@/composables/map/useMapListener'
import { usePlacementCrosshair } from '@/composables/map/useMapCrosshair'
import { useMapService } from '@/services/map/map.service'
import MapCrosshair from '@/components/map/placement/MapCrosshair.vue'
import { useUnits } from '@/composables/useUnits'
import { AppRoute } from '@/router/app-route'
import type { RouteBicycleType, RouteMode } from '@/types/routes.types'
import { exportRouteGpx } from '@/services/library/route-files.service'
import { formatDurationLong } from '@/lib/time-format'
import { Spinner } from '@/components/ui/spinner'
import { useUndoScope } from '@/composables/useUndoScope'

const props = defineProps<{ id?: string }>()

const router = useRouter()
const { t } = useI18n()
const store = useRouteBuilderStore()
const builder = useRouteBuilderService()
const routesService = useRoutesService()
const { formatDistance, formatElevation } = useUnits()

const {
  mode,
  stats,
  geometry,
  elevation,
  segments,
  isRouting,
  routeError,
  canUndo,
  canRedo,
  canRoute,
  hasWaypoints,
  isClosedLoop,
  preferences,
  followRoads,
} = storeToRefs(store)

const modes: { id: RouteMode; label: string; icon: Component }[] = [
  { id: 'walking', label: 'Walking', icon: FootprintsIcon },
  { id: 'cycling', label: 'Cycling', icon: BikeIcon },
  { id: 'driving', label: 'Driving', icon: CarFrontIcon },
]

const ANY_BIKE = 'any'
const bikeOptions = computed<ChipOption[]>(() => [
  { label: t('library.routeBuilder.bikes.hybrid'), value: ANY_BIKE },
  { label: t('library.routeBuilder.bikes.road'), value: 'Road' },
  { label: t('library.routeBuilder.bikes.gravel'), value: 'Mountain' },
])

function setBike(value: string | number | boolean | Array<string | number | boolean>) {
  const bike = value === ANY_BIKE || !value ? undefined : (value as RouteBicycleType)
  store.setPreferences({ bicycleType: bike })
}

const draftName = ref('')

function routeName(): string {
  return draftName.value || store.waypoints[0]?.name || store.waypoints.at(-1)?.name || t('library.routeBuilder.defaultName')
}

function exportGpx() {
  void exportRouteGpx({
    name: routeName(),
    mode: store.mode,
    body: builder.buildBody(),
  })
}


useMapListener(
  'click',
  (e) => builder.addWaypointAt(e.lngLat),
  { override: true },
)

useUndoScope({ undo: store.undo, redo: store.redo })

const mapService = useMapService()
const crosshair = usePlacementCrosshair(computed(() => true))

const crosshairGuideFrom = computed(() => {
  const last = store.waypoints.at(-1)
  return crosshair.target.value && last && !isClosedLoop.value ? mapService.project(last) : null
})

function addAtCrosshair() {
  const target = crosshair.target.value
  if (target) builder.addWaypointAt(target.lngLat)
}

onMounted(async () => {
  const imported = store.pendingImport
  if (imported) {
    store.pendingImport = null
    store.startEditing({
      routeId: null,
      mode: 'walking',
      scheme: 'server-key',
      waypoints: imported.waypoints,
      geometry: [],
    })
    draftName.value = imported.name
    return
  }
  if (props.id) {
    // Edit an existing saved route.
    const route =
      routesService && (await routesService.fetchRouteById(props.id))
    if (route?.body) {
      store.startEditing({
        routeId: route.id,
        mode: route.mode,
        scheme: route.scheme,
        waypoints: route.body.waypoints ?? [],
        geometry: route.body.geometry ?? [],
        elevation: route.body.elevation,
        segments: route.body.segments,
        stats: route.body.stats ?? null,
        preferences: route.body.preferences,
        pathMode: route.body.pathMode,
      })
      draftName.value = route.name ?? ''
    } else {
      store.start()
    }
  } else {
    store.start()
  }
})

// Reset clears the map line/markers when leaving the builder. We snapshot
// whether we're handing off to directions first so the directions store keeps
// its waypoints.
onBeforeRouteLeave(() => {
  store.reset()
})

const shapingActions = computed(() => [
  { label: t('general.undo'), icon: Undo2Icon, disabled: !canUndo.value, run: store.undo },
  { label: t('general.redo'), icon: Redo2Icon, disabled: !canRedo.value, run: store.redo },
  { label: t('library.routeBuilder.reverse'), icon: ArrowLeftRightIcon, disabled: !canRoute.value, run: store.reverse },
  {
    label: t(isClosedLoop.value ? 'library.routeBuilder.alreadyLoop' : 'library.routeBuilder.outAndBack'),
    icon: RepeatIcon,
    disabled: !canRoute.value || isClosedLoop.value,
    run: store.outAndBack,
  },
  {
    label: t(isClosedLoop.value ? 'library.routeBuilder.alreadyLoop' : 'library.routeBuilder.closeLoop'),
    icon: IterationCcwIcon,
    disabled: !canRoute.value || isClosedLoop.value,
    run: store.closeLoop,
  },
])

function close() {
  router.push({ name: AppRoute.LIBRARY_ROUTES })
}

function goToDirections() {
  if (builder.toDirections()) {
    router.push({ name: AppRoute.DIRECTIONS })
  }
}

const saveLabel = computed(() =>
  store.editingRouteId ? 'library.routeBuilder.save.changes' : 'library.routeBuilder.save.route',
)

const saveOpen = ref(false)
const saveName = ref('')
const saveDescription = ref('')
const savePrivate = ref(false)
const saving = ref(false)

function openSave() {
  saveName.value = draftName.value || store.waypoints[0]?.name || store.waypoints.at(-1)?.name || ''
  saveOpen.value = true
}

async function confirmSave() {
  if (!saveName.value.trim()) return
  saving.value = true
  const result = await builder.save({
    name: saveName.value.trim(),
    description: saveDescription.value.trim() || undefined,
    icon: 'Route',
    iconColor: 'cobalt',
    scheme: savePrivate.value ? 'user-e2ee' : 'server-key',
  })
  saving.value = false
  if (result) {
    saveOpen.value = false
    router.push({ name: AppRoute.ROUTE_DETAIL, params: { id: result.id } })
  }
}
</script>

<template>
  <PanelLayout>
    <div class="flex items-center justify-between mb-3">
      <h1 class="text-xl font-semibold">
        {{ t(store.editingRouteId ? 'library.routeBuilder.title.edit' : 'library.routeBuilder.title.create') }}
      </h1>
      <Button variant="ghost" size="icon" :aria-label="t('general.close')" @click="close">
        <XIcon class="size-4" />
      </Button>
    </div>

    <!-- Mode picker (same component as the Directions view) -->
    <Tabs
      :model-value="mode"
      class="mb-3"
      @update:model-value="(v) => v && store.setMode(v as RouteMode)"
    >
      <TabsList class="w-full flex">
        <TabsTrigger
          v-for="m in modes"
          :key="m.id"
          :value="m.id"
          class="grow"
          :title="m.label"
        >
          <component :is="m.icon" class="size-5" />
        </TabsTrigger>
      </TabsList>
    </Tabs>

    <!-- How new legs are drawn, and what the router favours -->
    <div class="flex flex-wrap gap-1.5 mb-2">
      <Chip
        variant="toggle"
        size="sm"
        :label="t('library.routeBuilder.followRoads')"
        :icon="RouteIcon"
        :model-value="followRoads"
        @update:model-value="(v) => (followRoads = v)"
      />
      <Chip
        v-if="mode !== 'driving'"
        variant="toggle"
        size="sm"
        :label="t('library.routeBuilder.avoidHills')"
        :icon="MountainIcon"
        :model-value="!!preferences.avoidHills"
        @update:model-value="(v) => store.setPreferences({ avoidHills: v })"
      />
      <template v-if="mode === 'cycling'">
        <Chip
          variant="toggle"
          size="sm"
          :label="t('library.routeBuilder.pavedOnly')"
          :icon="SquareIcon"
          :model-value="!!preferences.preferPaved"
          @update:model-value="(v) => store.setPreferences({ preferPaved: v })"
        />
        <Chip
          variant="dropdown"
          size="sm"
          :label="t('library.routeBuilder.bike')"
          :icon="BikeIcon"
          force-icon
          :options="bikeOptions"
          :dropdown-value="preferences.bicycleType ?? ANY_BIKE"
          :show-clear="false"
          @update:dropdown-value="setBike"
        />
      </template>
    </div>

    <!-- Shaping actions -->
    <TooltipProvider>
    <div class="flex items-center gap-0.5 mb-3">
      <Tooltip v-for="action in shapingActions" :key="action.label">
        <TooltipTrigger as-child>
          <Button
            variant="ghost"
            size="icon"
            :aria-label="action.label"
            :disabled="action.disabled"
            @click="action.run()"
          >
            <component :is="action.icon" class="size-4" />
          </Button>
        </TooltipTrigger>
        <TooltipContent>{{ action.label }}</TooltipContent>
      </Tooltip>

      <div class="flex-1" />

      <DropdownMenu>
        <DropdownMenuTrigger as-child>
          <Button variant="ghost" size="icon" :aria-label="t('general.more')">
            <EllipsisIcon class="size-4" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem :disabled="!canRoute" @click="exportGpx">
            <DownloadIcon /> {{ t('library.routeBuilder.exportGpx') }}
          </DropdownMenuItem>
          <DropdownMenuSeparator />
          <DropdownMenuItem :disabled="!hasWaypoints" @click="store.removeLastWaypoint()">
            <CornerUpLeftIcon /> {{ t('library.routeBuilder.removeLastPoint') }}
          </DropdownMenuItem>
          <DropdownMenuItem
            class="text-destructive"
            :disabled="!hasWaypoints"
            @click="store.clearWaypoints()"
          >
            <Trash2Icon /> {{ t('library.routeBuilder.clearAll') }}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
    </TooltipProvider>

    <!-- Stats card -->
    <div class="rounded-lg border p-3 mb-3">
      <div v-if="!canRoute" class="text-sm text-muted-foreground text-center py-3">
        {{ t('library.routeBuilder.hint') }}
      </div>
      <template v-else>
        <div class="flex items-baseline gap-3 flex-wrap">
          <span class="text-2xl font-semibold">
            {{ stats ? formatDistance(stats.distance) : '—' }}
          </span>
          <span
            v-if="stats"
            class="inline-flex items-center gap-1 text-sm text-muted-foreground"
          >
            <ClockIcon class="size-3.5" />
            {{ formatDurationLong(stats.duration) }}
          </span>
          <span
            v-if="stats?.elevationGain"
            class="inline-flex items-center gap-0.5 text-sm text-muted-foreground"
          >
            <ArrowUpRightIcon class="size-3.5" />
            {{ formatElevation(stats.elevationGain) }}
          </span>
          <span
            v-if="stats?.elevationLoss"
            class="inline-flex items-center gap-0.5 text-sm text-muted-foreground"
          >
            <ArrowDownRightIcon class="size-3.5" />
            {{ formatElevation(stats.elevationLoss) }}
          </span>
          <Spinner v-if="isRouting" size="icon" class="text-muted-foreground" />
        </div>
        <p v-if="routeError" class="text-sm text-destructive mt-1">
          {{ routeError }}
        </p>

        <RouteInsights
          v-if="geometry.length > 1"
          class="mt-3"
          :geometry="geometry"
          :elevation="elevation"
          :segments="segments"
          :mode="mode"
        />
      </template>
    </div>

    <div v-if="crosshair.enabled.value" class="mb-2">
      <MapCrosshair
        :container="crosshair.container.value"
        :point="crosshair.target.value?.point ?? null"
        :guide-from="crosshairGuideFrom"
        :label="t('measure.addPoint')"
        variant="secondary"
        @place="addAtCrosshair"
      />
    </div>

    <!-- Primary actions -->
    <div class="flex gap-2">
      <Button
        variant="outline"
        class="flex-1"
        :disabled="!canRoute"
        @click="goToDirections"
      >
        {{ t('directions.title') }}
      </Button>
      <Button class="flex-1" :disabled="!canRoute" @click="openSave">
        {{ t(saveLabel) }}
      </Button>
    </div>

    <!-- Save dialog -->
    <Dialog v-model:open="saveOpen">
      <DialogContent>
        <DialogHeader>
          <DialogTitle>
            {{ t(saveLabel) }}
          </DialogTitle>
          <DialogDescription>
            {{ t('library.routeBuilder.save.description') }}
          </DialogDescription>
        </DialogHeader>
        <div class="space-y-3">
          <Input
            v-model="saveName"
            :placeholder="t('library.routeBuilder.save.namePlaceholder')"
            autofocus
            @keydown.enter="confirmSave"
          />
          <Textarea
            v-model="saveDescription"
            :placeholder="t('library.routeBuilder.save.descriptionPlaceholder')"
            rows="3"
          />
          <label
            v-if="!store.editingRouteId"
            class="flex items-center justify-between gap-3 rounded-md border p-2.5"
          >
            <span class="text-sm">
              <span class="font-medium">{{ t('library.routeBuilder.save.private') }}</span>
              <span class="block text-xs text-muted-foreground">
                {{ t('library.routeBuilder.save.privateHint') }}
              </span>
            </span>
            <Switch
              :model-value="savePrivate"
              @update:model-value="(v) => (savePrivate = v)"
            />
          </label>
        </div>
        <DialogFooter>
          <Button variant="ghost" @click="saveOpen = false">{{ t('general.cancel') }}</Button>
          <Button :disabled="!saveName.trim() || saving" @click="confirmSave">
            <Spinner v-if="saving" class="size-3.5" />
            {{ t('general.save') }}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  </PanelLayout>
</template>
