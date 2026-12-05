<script setup lang="ts">
import { SHEET_CHROME_BAR } from '@/lib/sheet/sheet-context'
import dayjs from 'dayjs'
import { computed, onUnmounted, onMounted, inject, type Component } from 'vue'
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { useDirectionsService } from '@/services/directions/directions.service'
import { useMapListener } from '@/composables/map/useMapListener'
import {
  ChartNoAxesGanttIcon,
  ClockIcon,
  ListIcon,
  ListFilterIcon,
  SlidersHorizontalIcon,
  RefreshCwIcon,
} from 'lucide-vue-next'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { storeToRefs } from 'pinia'
import WaypointInput from '@/components/directions/WaypointInput.vue'
import WaypointTimePopover from '@/components/directions/WaypointTimePopover.vue'
import LegStrip from '@/components/directions/LegStrip.vue'
import { waypointLabel } from '@/lib/directions/waypoint-label'
import { legPick } from '@/lib/directions/leg-plan'
import TripScheduleList from '@/components/directions/TripScheduleList.vue'
import OfflineDataNotice from '@/components/offline/OfflineDataNotice.vue'
import TripList from '@/components/directions/TripList.vue'
import RoutingPreferences from '@/components/directions/preferences/RoutingPreferences.vue'
import TripModeToggles from '@/components/directions/preferences/TripModeToggles.vue'
import TripSortSelect from '@/components/directions/preferences/TripSortSelect.vue'
import {
  useNavigationPreferencesStore,
} from '@/stores/preferences/navigation-preferences.store'
import type { TripSort } from '@/lib/preferences/navigation-preferences'
import DirectionsLoading from '@/components/directions/DirectionsLoading.vue'
import TravelTimeLabel from '@/components/directions/TravelTimeLabel.vue'
import { MODE_ICONS } from '@/components/directions/mode-icons'
import {
  usePremiumNavigation,
} from '@/composables/guidance/usePremiumNavigation'
import { useModeTravelTimes } from '@/composables/directions/useModeTravelTimes'
import { useElementSize } from '@vueuse/core'
import { useSheetPeek } from '@/composables/sheet/useSheetPeek'
import { Waypoint, type WaypointTimeConstraint } from '@/types/map.types'
import { SelectedMode, type TripView } from '@/types/trip.types'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { EmptyState } from '@/components/ui/empty-state'
import { useConnectivity } from '@/composables/useConnectivity'
import ResponsivePopover from '@/components/responsive/ResponsivePopover.vue'
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { AppRoute } from '@/router/app-route'
import { freeModeFor } from '@/lib/guidance/free-roam'
import { useStartFreeRoam } from '@/composables/guidance/useStartFreeRoam'
import { getModeIcon } from '@/components/directions/travel-mode-icons'
import { CURRENT_LOCATION_ID } from '@/lib/directions/current-location'

const route = useRoute()
const { t } = useI18n()
const startFreeRoam = useStartFreeRoam()
const directionsService = useDirectionsService()
const { isOffline, onReconnected } = useConnectivity()
onReconnected(() => {
  if (!trips.value) void directionsService.getDirections()
})
const directionsStore = useDirectionsStore()

const { waypoints, trips, plannedOffline, selectedMode, departureTime, sortPreference, effectiveSort, tripView, groupTrips, isLoading, timezoneWarning, legPlans, activeLeg } =
  storeToRefs(directionsStore)
const navigationPreferences = useNavigationPreferencesStore()

const travelTimes = useModeTravelTimes()
const premiumNavigation = usePremiumNavigation()
const showTravelTimes = computed(() => premiumNavigation.value && waypoints.value.filter(wp => wp.lngLat).length >= 2)

const waypointInput = ref<InstanceType<typeof WaypointInput> | null>(null)

/** The stop the active leg leaves from, while nothing says when the rider leaves it. */
const waitingAt = computed(() => {
  if (legPlans.value[activeLeg.value]?.status !== 'waiting') return null
  const stop = waypoints.value.filter(wp => wp.lngLat)[activeLeg.value]
  return stop ? waypointLabel(stop) : null
})

/** Leaving now only makes sense once the rider can be there: not before the leg there arrives. */
const canLeaveNow = computed(() => {
  const arrival = legPick(legPlans.value[activeLeg.value - 1])?.endTime
  return !arrival || new Date(arrival).getTime() <= Date.now()
})

const refreshing = ref(false)

async function refresh() {
  refreshing.value = true
  try {
    await directionsService.replan()
  } finally {
    refreshing.value = false
  }
}

const showPreferences = ref(false)
const showModeFilter = ref(false)
const modesFiltered = computed(() => navigationPreferences.excludedModes.length > 0)

// The waypoint/options/sort controls stay pinned while results scroll under
// them. This element is also the dynamic-peek anchor: on mobile the sheet
// sizes its peek detent to fit down to its bottom, so peek shows just the
// inputs (no trip results). The sheet only measures it while unscrolled, so
// the sticky pinning never skews the measurement. useSheetPeek no-ops on
// desktop (no sheet provider).
const { peekRef } = useSheetPeek()
// Measure the border-box (includes padding) so the time axis docks flush
// below the controls — content-box would leave the axis tucked ~24px behind
// them, hiding the time labels.
const { height: controlsHeight } = useElementSize(peekRef, undefined, {
  box: 'border-box',
})

// On mobile, opt the host sheet into its opaque chrome bar — the pinned
// inputs need to clear the drag handle / close button, and the suggestions
// must scroll cleanly beneath them. No-op on desktop (no sheet provider).
const sheetChromeBar = inject(SHEET_CHROME_BAR, null)
onMounted(() => {
  if (sheetChromeBar) sheetChromeBar.value = true
  directionsService.refreshCurrentLocation()
})
onUnmounted(() => {
  if (sheetChromeBar) sheetChromeBar.value = false
})

const selectedSort = computed({
  get: () => effectiveSort.value,
  set: (sort: TripSort) => {
    const fallback = navigationPreferences.sortPreference ?? 'balanced'
    sortPreference.value = sort === fallback ? null : sort
  },
})

/** When the trip leaves, or when it has to arrive: one or the other, never both. */
const tripTime = computed<WaypointTimeConstraint | null>(() => {
  const arrival = waypoints.value.at(-1)?.timeConstraint
  if (arrival?.mode === 'arriveBy' && arrival.time) return arrival
  return departureTime.value ? { mode: 'departAfter', time: departureTime.value } : null
})

function setTripTime(constraint: WaypointTimeConstraint | null) {
  const time = constraint?.time ?? null
  departureTime.value = constraint?.mode === 'departAfter' ? time : null
  const arrival: WaypointTimeConstraint | null = constraint?.mode === 'arriveBy' && time
    ? { mode: 'arriveBy', time }
    : null
  const last = waypoints.value.length - 1
  if ((waypoints.value[last]?.timeConstraint ?? null) === arrival) return
  directionsService.setWaypoints(waypoints.value.map((wp, i) => (i === last ? { ...wp, timeConstraint: arrival } : wp)))
}

const tripTimeLabel = computed(() => {
  const constraint = tripTime.value
  if (!constraint?.time) return t('directions.waypointTime.nowShort')
  const at = dayjs(constraint.time)
  const time = at.isSame(dayjs(), 'day') ? at.format('h:mm A') : at.format('MMM D, h:mm A')
  return constraint.mode === 'arriveBy'
    ? t('directions.waypointTime.arriveByTime', { time })
    : t('directions.waypointTime.leaveAtTime', { time })
})

const now = ref(new Date())

// Tear down on unmount rather than in onBeforeRouteLeave: the leave guard runs
// mid-navigation while the route is still /directions, so clearing waypoints
// there fires the service's syncUrl watcher, which issues a router.replace
// (?mode=…) that cancels the outgoing close navigation and traps the drawer
// open until a second click. By onUnmounted the route has committed, so syncUrl
// bails on its /directions path guard. `route.name` is the committed
// destination here — skip clearing when drilling into a trip detail.
onUnmounted(() => {
  // Keep trips alive when drilling into a trip detail — TripDetail needs them.
  if (route.name === AppRoute.TRIP) return
  directionsService.clearTrip()
})

const modes: Array<{ type: SelectedMode; icon: Component; label: string }> = [
  {
    type: 'multi',
    icon: MODE_ICONS.multi,
    label: 'All modes',
  },
  {
    type: 'walking',
    icon: MODE_ICONS.walking,
    label: 'Walking',
  },
  {
    type: 'biking',
    icon: MODE_ICONS.biking,
    label: 'Cycling',
  },
  {
    type: 'transit',
    icon: MODE_ICONS.transit,
    label: 'Transit',
  },
  {
    type: 'driving',
    icon: MODE_ICONS.driving,
    label: 'Driving',
  },
]

// From here with nowhere chosen yet, navigation can start without a destination.
const freeRoamMode = computed(() => {
  const [origin, ...rest] = waypoints.value
  if (origin?.place?.id !== CURRENT_LOCATION_ID || rest.some(wp => wp.lngLat)) return null
  return freeModeFor(selectedMode.value === 'multi' ? 'driving' : selectedMode.value)
})

// Override default click behavior to add waypoints instead of navigating
useMapListener(
  'click',
  data => {
    directionsService.fillWaypoint({
      lngLat: data.lngLat,
      place:
        data.poi && data.poi.name
          ? {
              id: `${data.poi.poiType}/${data.poi.osmId}`,
              name: {
                value: data.poi.name,
                sourceId: 'osm',
              },
              placeType: {
                value: 'poi',
                sourceId: 'osm',
              },
              geometry: {
                value: {
                  type: 'point',
                  center: data.lngLat,
                },
                sourceId: 'osm',
              },
            }
          : undefined,
    })
  },
  { override: true },
)
</script>

<template>
  <PanelLayout>
    <!-- The host sheet owns the one scroll surface (LeftSheet Card on
         desktop, BottomSheet's data-sheet-scroll on mobile); this view just
         flows content into it. A nested overflow container is what broke
         scrolling inside the mobile sheet. Title + mode tabs scroll away;
         the controls and the timeline axis pin with `position: sticky`,
         docking below the sheet's own chrome via `--sheet-sticky-top`. -->

    <!-- Collapsing header — title + tabs scroll up and out of view. -->
    <div class="space-y-3">
      <h1 class="text-2xl font-semibold">Directions</h1>
      <Tabs v-model="selectedMode">
        <TabsList class="w-full flex" :class="showTravelTimes && 'h-auto'">
          <TabsTrigger
            v-for="(mode, i) in modes"
            :key="i"
            :value="mode.type"
            class="grow basis-0 min-w-0"
            :class="[
              showTravelTimes && 'flex-col gap-1 px-1 py-1.5',
              travelTimes[mode.type]?.state === 'none' && 'opacity-40',
            ]"
            :title="mode.label"
          >
            <component :is="mode.icon" class="size-5" />
            <TravelTimeLabel v-if="showTravelTimes" :time="travelTimes[mode.type] ?? { state: 'unknown' }" />
          </TabsTrigger>
        </TabsList>
      </Tabs>
    </div>

    <!-- Pinned controls — pin to the top of the host scroll surface (which on
         mobile sits just below the sheet's opaque chrome bar). pt-3 keeps the
         inputs off the chrome; the full-bleed background fades in from the top
         so content scrolling underneath dissolves rather than clipping. -->
    <div
      ref="peekRef"
      class="sticky z-30 -mx-3 px-3 pt-3 pb-3 space-y-3 bg-gradient-to-b from-background/0 to-background"
      :style="{ top: 'var(--sheet-sticky-top, 0px)' }"
    >
      <WaypointInput
        ref="waypointInput"
        :model-value="waypoints"
        @update:modelValue="directionsService.setWaypoints"
      />

      <LegStrip v-if="legPlans.length" />

      <!-- Departure time + sort + preferences -->
      <div class="flex items-center gap-1.5">
        <WaypointTimePopover
          trip
          :model-value="tripTime"
          :index="0"
          :waypoint-count="2"
          :earliest="now"
          @update:open="open => open && (now = new Date())"
          @update:model-value="setTripTime"
        >
          <template #trigger>
            <Button
              variant="outline"
              size="sm"
              class="h-7 gap-1.5 text-xs font-normal"
              :class="tripTime && 'border-primary/40 text-primary'"
            >
              <ClockIcon class="size-3.5" />
              {{ tripTimeLabel }}
            </Button>
          </template>
        </WaypointTimePopover>

        <div class="flex-1" />

        <ResponsivePopover
          v-if="selectedMode === 'multi'"
          v-model:open="showModeFilter"
          side="bottom"
          :side-offset="6"
          align="end"
          desktop-content-class="w-60 p-4"
          mobile-content-class="px-4 pb-4"
          fit-content
        >
          <template #trigger>
            <Button
              variant="outline"
              size="sm"
              class="relative h-7 w-7 p-0 shrink-0"
              :class="showModeFilter && 'bg-accent'"
              :title="t('directions.tripModes.filter')"
            >
              <ListFilterIcon class="size-3.5" />
              <span
                v-if="modesFiltered"
                class="absolute top-1 right-1 size-1.5 rounded-full bg-primary"
              />
            </Button>
          </template>

          <template #content>
            <TripModeToggles />
          </template>
        </ResponsivePopover>

        <TripSortSelect
          v-model="selectedSort"
          trigger-class="h-7 w-[150px] text-xs"
          item-class="text-xs"
        />

        <DropdownMenu>
          <DropdownMenuTrigger as-child>
            <Button
              variant="outline"
              size="sm"
              class="h-7 w-7 p-0 shrink-0"
              :title="t('directions.view.title')"
            >
              <ChartNoAxesGanttIcon v-if="tripView === 'timeline'" class="size-3.5" />
              <ListIcon v-else class="size-3.5" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" class="w-48">
            <DropdownMenuRadioGroup
              :model-value="tripView"
              @update:model-value="(v) => (tripView = v as TripView)"
            >
              <DropdownMenuRadioItem value="timeline">
                {{ t('directions.view.timeline') }}
              </DropdownMenuRadioItem>
              <DropdownMenuRadioItem value="list">
                {{ t('directions.view.list') }}
              </DropdownMenuRadioItem>
            </DropdownMenuRadioGroup>
            <DropdownMenuSeparator />
            <DropdownMenuCheckboxItem v-model="groupTrips" @select.prevent>
              {{ t('directions.view.group') }}
            </DropdownMenuCheckboxItem>
          </DropdownMenuContent>
        </DropdownMenu>

        <Button
          v-if="trips"
          variant="outline"
          size="sm"
          class="h-7 w-7 p-0 shrink-0"
          :title="t('directions.refresh')"
          :disabled="refreshing"
          @click="refresh"
        >
          <RefreshCwIcon class="size-3.5" :class="refreshing && 'animate-spin'" />
        </Button>

        <ResponsivePopover
          v-model:open="showPreferences"
          side="bottom"
          :side-offset="6"
          align="end"
          desktop-content-class="w-[24.5rem] p-0"
          mobile-content-class="px-2"
        >
          <template #trigger>
            <Button
              variant="outline"
              size="sm"
              class="h-7 w-7 p-0 shrink-0"
              :class="showPreferences && 'bg-accent'"
              title="Route preferences"
            >
              <SlidersHorizontalIcon class="size-3.5" />
            </Button>
          </template>

          <template #content="{ close }">
            <RoutingPreferences :selected-mode="selectedMode" />
            <div class="hidden md:flex justify-end px-4 py-3 border-t">
              <Button size="sm" @click="close">
                {{ t('general.done') }}
              </Button>
            </div>
          </template>
        </ResponsivePopover>
      </div>
    </div>

    <!-- Timezone warning -->
    <div
      v-if="timezoneWarning"
      class="mb-2 flex items-center gap-2 px-3 py-2 bg-amber-50 dark:bg-amber-950/30 rounded-md text-sm"
    >
      <ClockIcon class="size-4 text-amber-600 dark:text-amber-400 shrink-0" />
      <span class="text-amber-800 dark:text-amber-200">
        {{ t('directions.timezoneOffset', { offset: timezoneWarning.offsetDifferenceText }) }}
      </span>
    </div>

    <!-- Loading — centered in the open space below the inputs -->
    <div
      v-if="isLoading"
      class="flex items-center justify-center min-h-[55dvh]"
    >
      <DirectionsLoading />
    </div>

    <!-- Trips results — the time-scaled timeline, or a plain list -->
    <template v-else-if="trips">
      <OfflineDataNotice v-if="plannedOffline" :text="t('offlineMaps.notice.directions')" class="mb-2" />
      <TripScheduleList
        v-if="tripView === 'timeline'"
        :trips="trips"
        :sticky-top="controlsHeight"
        :grouped="groupTrips"
        class="-mx-3"
      />
      <TripList v-else :trips="trips" :grouped="groupTrips" class="-mx-3" />
    </template>

    <div v-else-if="waitingAt !== null" class="flex min-h-[30dvh] flex-col items-center justify-center gap-4 px-6 text-center">
      <div class="space-y-1">
        <p class="text-base font-medium">{{ t('directions.legs.waitingTitle', { place: waitingAt }) }}</p>
        <p class="text-sm text-muted-foreground">{{ t('directions.legs.waitingBody') }}</p>
      </div>
      <div class="flex gap-2">
        <Button v-if="canLeaveNow" @click="directionsService.leaveNow(activeLeg)">{{ t('directions.legs.leaveNow') }}</Button>
        <Button :variant="canLeaveNow ? 'outline' : 'default'" @click="waypointInput?.openTime(activeLeg)">
          <ClockIcon class="mr-1.5 size-4" />
          {{ t('directions.legs.setTime') }}
        </Button>
      </div>
    </div>

    <div v-else-if="freeRoamMode" class="flex min-h-[30dvh] items-center justify-center">
      <Button variant="secondary" class="rounded-full" @click="startFreeRoam(freeRoamMode)">
        <component :is="getModeIcon(freeRoamMode)" class="mr-2 size-4" />
        {{ t(`guidance.free.withoutDestination.${freeRoamMode}`) }}
      </Button>
    </div>

    <EmptyState
      v-else-if="isOffline && waypoints.some(wp => wp.lngLat)"
      :title="t('offline.emptyState.title')"
      offline
      class="mt-16"
      @retry="directionsService.getDirections()"
    />

    <!-- No results -->
    <div
      v-else-if="waypoints.some(wp => wp.lngLat)"
      class="flex items-center justify-center min-h-[40dvh] text-center text-muted-foreground"
    >
      <p class="text-sm">No routes found</p>
    </div>
  </PanelLayout>
</template>
