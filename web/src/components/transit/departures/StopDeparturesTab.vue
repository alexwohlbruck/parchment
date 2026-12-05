<script setup lang="ts">
import { safeHref } from '@/lib/safe-href'
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { TransitDeparture, TransitStopInfo } from '@/types/place.types'
import { WidgetType } from '@/types/place.types'
import { ClockIcon, ExternalLinkIcon } from 'lucide-vue-next'
import RouteHeading from '@/components/transit/departures/RouteHeading.vue'
import DepartureTimes from '@/components/transit/departures/DepartureTimes.vue'
import ServiceAlerts from '@/components/transit/alerts/ServiceAlerts.vue'
import ServiceAlertBadge from '@/components/transit/alerts/ServiceAlertBadge.vue'
import { useTransitAlerts } from '@/composables/transit/useTransitAlerts'
import { filterSkippedDepartures } from '@/lib/transit/alert-service-overrides'
import { alertsFor, worstAlert } from '@/lib/transit/transit-alerts'
import { fetchWidget } from '@/services/place/place-widgets.service'
import { useExternalLink } from '@/composables/useExternalLink'
import { useStopBoard } from '@/composables/transit/useStopBoard'
import { formatCountdown, type BoardDeparture } from '@/lib/transit/transit-departures'
import { transferLinesOf, type StationLine } from '@/lib/transit/station-lines'
import StationTransfers from '@/components/transit/departures/StationTransfers.vue'
import { formatDepartureTime, getMinutesUntil } from '@/lib/transit/departure-time'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import SheetPageHeader from '@/components/sheet/SheetPageHeader.vue'
import { useOpenDeparture } from '@/composables/transit/useOpenDeparture'

/** Matches the server's expanded board window (24h). */
const EXPANDED_WINDOW_MINUTES = 1440

const props = defineProps<{
  transitInfo: TransitStopInfo
  /** Params the transit widget was fetched with — reused to reach further
   *  ahead when the rider asks for later departures. */
  widgetParams?: Record<string, string>
  /** When rendered inside a place tab: drop the page chrome (header/padding). */
  embedded?: boolean
}>()

const { t } = useI18n()
const { openExternalLink } = useExternalLink()
const openDeparture = useOpenDeparture()

/** Runs loaded on demand replace the widget's opening set. */
const laterDepartures = ref<TransitDeparture[] | null>(null)
const isLoadingMore = ref(false)

watch(
  () => props.transitInfo,
  () => { laterDepartures.value = null },
)

// Same rule the widget applies: runs a skip alert disowns come off the
// board; the ones after the window stay, because they say when it lifts.
const departures = computed((): TransitDeparture[] => {
  const raw = laterDepartures.value || props.transitInfo?.departures || []
  return filterSkippedDepartures(raw, stopAlerts.value, [
    props.transitInfo?.stopId,
    props.transitInfo?.parentStation,
  ])
})

const { currentTime, routeGroups, transferStations, openTransferStation, openRoute } = useStopBoard(
  () => props.transitInfo,
  departures,
)

/** Lines an in-station transfer reaches — listed below the board, since they
 *  do not depart from here. */
const transferLines = computed(() => transferLinesOf(props.transitInfo?.routes))

// One query covers the whole board: the stop itself plus every line calling
// at it, so each route heading can carry its own badge off a single fetch.

const alertQuery = computed(() => {
  const feedId = props.transitInfo?.feedId
  const stopId = props.transitInfo?.stopId
  if (!feedId || !stopId) return null
  return {
    feedId,
    stopIds: [stopId],
    // Off the RAW board, not the filtered one — the filter reads these
    // alerts, and a query that read the filter back would chase itself.
    routeIds: [...new Set(
      (laterDepartures.value || props.transitInfo?.departures || [])
        .map((d) => d.route?.id)
        .filter(Boolean) as string[],
    )],
    includeUpcoming: true,
  }
})

const { inEffect: stopAlerts } = useTransitAlerts(alertQuery)

/** The one alert a route heading's badge stands for, if any. */
function routeAlert(routeId: string) {
  return worstAlert(alertsFor(stopAlerts.value, { routeId }))
}

/** True when nothing on the board runs today — the stop is shut for the night
 *  and every run shown belongs to a later day. */
const isClosedForToday = computed(
  () =>
    routeGroups.value.length > 0 &&
    routeGroups.value.every((group) =>
      group.directions.every((dir) => dir.departures[0]?.dayLabel),
    ),
)

const canLoadMore = computed(
  () => Boolean(props.transitInfo?.hasMore) && !laterDepartures.value,
)

/** Refetch the same stops over a wider window. */
async function loadLaterDepartures() {
  if (isLoadingMore.value || !props.widgetParams) return
  isLoadingMore.value = true
  try {
    const widget = await fetchWidget<TransitStopInfo>(WidgetType.TRANSIT, {
      ...props.widgetParams,
      window: String(EXPANDED_WINDOW_MINUTES),
    })
    laterDepartures.value = widget.data.value?.departures || []
  } catch {
    // Leave the opening board in place — it's still valid, just shorter.
  } finally {
    isLoadingMore.value = false
  }
}

function formatMin(dep: BoardDeparture): string {
  return formatCountdown(dep, currentTime.value) || formatDepartureTime(dep)
}

function isSoon(dep: BoardDeparture | undefined): boolean {
  const mins = dep ? getMinutesUntil(dep, currentTime.value) : null
  return mins !== null && mins <= 1
}

function openTransitlandLink() {
  if (props.transitInfo?.onestopId) {
    openExternalLink(`https://www.transit.land/stops/${props.transitInfo.onestopId}`, '_blank')
  }
}
</script>

<template>
  <component :is="embedded ? 'div' : PanelLayout">
    <SheetPageHeader
      v-if="!embedded"
      :title="transitInfo?.name || t('place.transit.transitStop')"
    />

    <div v-if="transitInfo?.code" class="text-xs text-muted-foreground mb-3 -mt-1">
      Stop ID: {{ transitInfo.code }}
    </div>

    <!-- Service has finished for the day; everything below is a later day -->
    <div
      v-if="isClosedForToday"
      class="mb-4 rounded-md bg-muted/60 px-3 py-2 text-xs text-muted-foreground"
    >
      {{ t('place.transit.noMoreToday') }}
    </div>

    <ServiceAlerts
      :query="alertQuery"
      :title="t('place.transit.alerts.atThisStop')"
      class="mb-4"
    />

    <div v-if="routeGroups.length > 0" class="space-y-5">
      <section v-for="group in routeGroups" :key="group.routeKey">
        <RouteHeading
          :route="group.route"
          :lat="transitInfo?.lat"
          :lng="transitInfo?.lng"
          class="mb-3"
          @click="openRoute(group.route.id)"
        >
          <ServiceAlertBadge
            v-if="routeAlert(group.route.id)"
            :alert="routeAlert(group.route.id)!"
          />
        </RouteHeading>

        <!-- Departure table: one row per direction -->
        <div class="space-y-2">
          <div
            v-for="dir in group.directions"
            :key="dir.headsign"
            class="grid gap-x-3 items-baseline"
            style="grid-template-columns: 1fr auto"
          >
            <!-- Row 1: headsign + next 2 countdowns -->
            <button
              type="button"
              class="text-sm truncate text-left"
              @click="dir.departures[0] && openDeparture(transitInfo?.feedId, dir.departures[0])"
            >{{ dir.headsign }}</button>
            <DepartureTimes
              :departures="dir.departures.slice(0, 2)"
              :format="formatMin"
              :feed-id="transitInfo?.feedId"
              :first-soon="isSoon(dir.departures[0])"
              class="gap-1 justify-end"
            />

            <DepartureTimes
              v-if="dir.departures.length > 2"
              :departures="dir.departures.slice(2, 8)"
              :format="formatDepartureTime"
              :feed-id="transitInfo?.feedId"
              muted
              class="col-span-2 gap-1 flex-wrap"
            >
              <span v-if="dir.departures.length > 8" class="text-xs text-muted-foreground">
                +{{ dir.departures.length - 8 }} more
              </span>
            </DepartureTimes>
          </div>
        </div>
      </section>

      <!-- The opening board covers a few hours; the rest of the day is a tap away -->
      <button
        v-if="canLoadMore && widgetParams"
        type="button"
        class="w-full rounded-md border py-2 text-sm text-muted-foreground hover:text-foreground hover:bg-muted/50 transition-colors disabled:opacity-60"
        :disabled="isLoadingMore"
        @click="loadLaterDepartures"
      >
        {{ isLoadingMore ? t('place.transit.loadingMore') : t('place.transit.showLaterDepartures') }}
      </button>
    </div>

    <!-- No departures -->
    <div v-else class="text-center py-12 text-muted-foreground">
      <ClockIcon class="h-10 w-10 mx-auto mb-3 opacity-40" />
      <p class="text-sm">{{ t('place.transit.noUpcomingDepartures') }}</p>
      <p class="text-xs mt-1">{{ t('place.transit.checkBackLater') }}</p>
    </div>

    <StationTransfers
      :stations="transferStations"
      :now="currentTime"
      :lines="transferLines"
      :lat="transitInfo?.lat"
      :lng="transitInfo?.lng"
      :feed-id="transitInfo?.feedId"
      class="mt-6"
      @open="(line: StationLine) => openRoute(line.id)"
      @open-route="(routeId: string) => openRoute(routeId)"
        @open-station="openTransferStation"
    />

    <!-- Footer -->
    <div class="mt-6 pt-3 border-t space-y-2 text-xs text-muted-foreground">
      <div v-if="departures.length > 0 && departures[0].agency">
        Operated by
        <a
          v-if="safeHref(departures[0].agency?.url)"
          :href="safeHref(departures[0].agency?.url)"
          target="_blank"
          class="text-primary hover:underline"
        ><strong>{{ departures[0].agency.name }}</strong></a>
        <strong v-else>{{ departures[0].agency?.name }}</strong>
      </div>
      <button
        v-if="transitInfo?.onestopId"
        type="button"
        class="flex items-center gap-1 hover:text-foreground transition-colors"
        @click="openTransitlandLink"
      >
        <ExternalLinkIcon class="h-3 w-3" />
        View on Transitland
      </button>
    </div>
  </component>
</template>
