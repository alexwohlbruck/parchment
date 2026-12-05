<script setup lang="ts">
/**
 * Transit departures widget — Apple Maps style.
 *
 * Compact, scannable layout:
 *   Route badge + name
 *     Headsign     Now, 7 min  📶
 *     Headsign     12, 25 min  📶
 */
import { computed, markRaw, onBeforeUnmount, onUnmounted, watch } from 'vue'
import { setPlaceTransitLines, usePlaceTransferLines } from '@/composables/transit/usePlaceTransitLines'
import type { StationLine } from '@/lib/transit/station-lines'
import { useTransitAlerts } from '@/composables/transit/useTransitAlerts'
import { alertStopSkips, filterSkippedDepartures } from '@/lib/transit/alert-service-overrides'
import { usePortolanTransitService } from '@/services/layers/features/portolan/portolan-transit.service'
import { useI18n } from 'vue-i18n'
import type { Place, TransitDeparture, TransitStopInfo } from '@/types/place.types'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { ChevronRightIcon } from 'lucide-vue-next'
import RouteHeading from '@/components/transit/departures/RouteHeading.vue'
import DepartureTimes from '@/components/transit/departures/DepartureTimes.vue'
import { usePlaceTabs } from '@/composables/place/usePlaceTabs'
import { useStopBoard } from '@/composables/transit/useStopBoard'
import { formatCountdown, type BoardDeparture } from '@/lib/transit/transit-departures'
import StationTransfers from '@/components/transit/departures/StationTransfers.vue'
import StopDeparturesTab from '@/components/transit/departures/StopDeparturesTab.vue'
import { useOpenDeparture } from '@/composables/transit/useOpenDeparture'

const props = defineProps<{
  place?: Partial<Place>
  transitInfo?: TransitStopInfo
  /** Passed to the full board so it can reach further ahead on demand. */
  widgetParams?: Record<string, string>
}>()

const { t } = useI18n()
const { register, unregister, activate } = usePlaceTabs()
const openDeparture = useOpenDeparture()

const transitInfo = computed((): TransitStopInfo | null => {
  return props.transitInfo || props.place?.transit?.value || null
})

const hasTransitData = computed(() => {
  return transitInfo.value && (transitInfo.value.onestopId || transitInfo.value.stopId || transitInfo.value.departures?.length)
})

const portolan = usePortolanTransitService()

// The board with the runs a skip alert disowns removed — a station closed
// for a parade until 9:30 must not list a 2 "in 5 minutes". Judged per run
// against the alert's window, so the trains after it stay: their times ARE
// the reopening.
const departures = computed((): TransitDeparture[] => {
  const raw = transitInfo.value?.departures || []
  return filterSkippedDepartures(raw, stopAlertsInEffect.value, [
    transitInfo.value?.stopId,
    transitInfo.value?.parentStation,
  ])
})

/** Every line serving this station, across its whole transfer complex.
 *  Rendered by the place header next to the title (Apple-Maps style) —
 *  published there as soon as the widget data arrives. */
const stationLines = computed(() => transitInfo.value?.routes || [])

/**
 * Which of those lines have a run on the board.
 *
 * This is the honest reading of "in service": the board looked ahead
 * `windowMinutes` and this line had nothing in it. Systems shorten and
 * suspend lines by hour — the MTA's B stops at night, the 5 runs a
 * fraction of its route — and a bullet that looks identical at 3am to
 * one at 3pm is telling the rider something false.
 *
 * Published alongside the lines rather than computed in the header,
 * because the departures live here.
 */
const runningRouteIds = computed(() => {
  const ids = new Set<string>()
  for (const d of departures.value) if (d.route?.id) ids.add(d.route.id)
  return ids
})

// The stop's own alerts. The board reads MOTIS — the schedule plus what
// realtime reached it — and a planned skip often never does: on parade day
// Eastern Pkwy's board went on listing 2s and 3s at a station all three
// lines were skipping. The agency's skip alert outranks a scheduled run.
const stopAlertQuery = computed(() => {
  const feedId = transitInfo.value?.feedId
  const stopId = transitInfo.value?.stopId
  return feedId && stopId ? { feedId, stopIds: [stopId] } : null
})
const { inEffect: stopAlertsInEffect } = useTransitAlerts(stopAlertQuery)

/** Board answers minus alert skips — what is truly calling here now. */
const servedRouteIds = computed(() => {
  const running = runningRouteIds.value
  if (!running.size) return running
  const stopId = transitInfo.value?.stopId
  const parent = transitInfo.value?.parentStation
  const skips = alertStopSkips(stopAlertsInEffect.value)
  const skipped = new Set([
    ...(stopId ? skips.get(stopId) ?? [] : []),
    ...(parent ? skips.get(parent) ?? [] : []),
  ])
  if (!skipped.size) return running
  return new Set([...running].filter((id) => !skipped.has(id)))
})

watch(
  [stationLines, servedRouteIds],
  ([lines, running]) =>
    setPlaceTransitLines(props.place?.id, lines, {
      feedId: transitInfo.value?.feedId,
      runningRouteIds: running,
      // The board vouched even when the skips emptied it: a station every
      // line passes today should show every bullet dimmed, not all lit.
      serviceKnown: runningRouteIds.value.size > 0,
    }),
  { immediate: true },
)

/**
 * The same reading, given to the map, so this station's bullets there fade
 * exactly as the ones under the title do.
 *
 * The map's own answer comes from the tiles' activity masks, which are a
 * WEEKLY timetable: today is a Monday, so they report the Monday service
 * even when the agency is running a Sunday one for the holiday. Only a
 * board knows that, and this is a board.
 */
watch(
  [() => transitInfo.value?.stopId, servedRouteIds],
  ([stopId, running]) => {
    // An emptied set still publishes — the map should dim every bullet at
    // a station the boards answered for and the alerts emptied. Only a
    // board that never answered publishes nothing.
    portolan.setStopService(
      'place',
      stopId && runningRouteIds.value.size ? new Map([[stopId, running]]) : null,
    )
  },
  { immediate: true },
)

onUnmounted(() => portolan.setStopService('place', null))

const { currentTime, routeGroups, transferStations, openTransferStation, openRoute } = useStopBoard(
  transitInfo,
  departures,
  { limit: 3 },
)

const agencyName = computed(() => {
  const first = departures.value[0]
  return first?.agency?.name || null
})

const TAB_ID = 'transit'
watch(
  [hasTransitData, transitInfo],
  () => {
    if (hasTransitData.value && transitInfo.value) {
      register({
        id: TAB_ID,
        label: t('place.transit.departures'),
        component: markRaw(StopDeparturesTab),
        props: { transitInfo: transitInfo.value, widgetParams: props.widgetParams },
        order: 10,
      })
    } else {
      unregister(TAB_ID)
    }
  },
  { immediate: true },
)
onBeforeUnmount(() => unregister(TAB_ID))

function openFullTransit() {
  if (!transitInfo.value) return
  activate(TAB_ID)
}

/** Lines reached by an in-station transfer — their own section below the
 *  board, because they do not depart from here. */
const transferLines = usePlaceTransferLines(computed(() => props.place?.id))
</script>

<template>
  <Card v-if="hasTransitData">
    <CardHeader class="p-3 pb-0">
      <button
        type="button"
        class="flex items-center justify-between gap-2 w-full text-left group"
        @click="openFullTransit"
      >
        <CardTitle class="text-base">
          {{ t('place.transit.departures') }}
        </CardTitle>
        <ChevronRightIcon class="w-4 h-4 shrink-0 text-muted-foreground group-hover:text-foreground transition-colors" />
      </button>

    </CardHeader>

    <CardContent class="p-3 pt-2">
      <div v-if="routeGroups.length > 0" class="space-y-4">
        <div
          v-for="group in routeGroups"
          :key="group.routeKey"
        >
          <RouteHeading
            :route="group.route"
            :lat="transitInfo?.lat"
            :lng="transitInfo?.lng"
            class="mb-2"
            @click="openRoute(group.route.id)"
          />

          <!-- Direction rows -->
          <div class="space-y-1.5 ml-1">
            <div
              v-for="dir in group.directions"
              :key="dir.headsign"
              class="flex items-center justify-between gap-3"
            >
              <button
                type="button"
                class="text-sm truncate min-w-0 text-left"
                @click="dir.departures[0] && openDeparture(transitInfo?.feedId, dir.departures[0])"
              >{{ dir.headsign }}</button>
              <DepartureTimes
                :departures="dir.departures"
                :format="(dep: BoardDeparture) => formatCountdown(dep, currentTime)"
                :feed-id="transitInfo?.feedId"
                class="gap-0.5 shrink-0"
              />
            </div>
          </div>
        </div>
      </div>

      <!-- No departures -->
      <div v-else class="py-4 text-center text-sm text-muted-foreground">
        {{ t('place.transit.noUpcomingDepartures') }}
      </div>

      <StationTransfers
        :stations="transferStations"
        :now="currentTime"
        :lines="transferLines"
        :lat="transitInfo?.lat"
        :lng="transitInfo?.lng"
        :feed-id="transitInfo?.feedId"
        @open="(line: StationLine) => openRoute(line.id)"
        @open-route="(routeId: string) => openRoute(routeId)"
        @open-station="openTransferStation"
      />

      <!-- Agency attribution -->
      <div v-if="agencyName" class="mt-3 pt-2 border-t text-xs text-muted-foreground">
        Transit information provided by {{ agencyName }}
      </div>
    </CardContent>
  </Card>
</template>
