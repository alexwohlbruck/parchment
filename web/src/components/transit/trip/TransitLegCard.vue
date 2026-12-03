<script setup lang="ts">
import type { TripSegmentView } from '@/lib/directions/trip-response'
import { computed, ref, watch, type HTMLAttributes } from 'vue'
import { useI18n } from 'vue-i18n'
import { AlertTriangleIcon, ArrowRight, ChevronDownIcon } from 'lucide-vue-next'
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@/components/ui/collapsible'
import RouteBullet from '@/components/transit/bullets/RouteBullet.vue'
import RealtimeIndicator from '@/components/transit/departures/RealtimeIndicator.vue'
import DepartureBoard from '@/components/transit/departures/DepartureBoard.vue'
import type { BoardCard } from '@/lib/transit/departure-board.types'
import ServiceAlertRow from '@/components/transit/alerts/ServiceAlertRow.vue'
import ServiceAlertCard from '@/components/transit/alerts/ServiceAlertCard.vue'
import BoardingHint from './BoardingHint.vue'
import LegCardSurface from '@/components/directions/trip/LegCardSurface.vue'
import { TRIP_MODE_COLORS, formatClock, rideDirection, segmentRail } from '@/lib/directions/trip-display'
import { getSegmentIcon } from '@/components/directions/travel-mode-icons'
import { formatDurationLong } from '@/lib/time-format'
import type { ServiceAlert } from '@/types/transit.types'

const props = defineProps<{
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  segment: TripSegmentView
  /** Colour of the timeline rail arriving above the card. */
  railAbove?: { class?: HTMLAttributes['class']; style?: HTMLAttributes['style'] }
  alerts?: ServiceAlert[]
  openAlertId?: string | null
  boardCards?: BoardCard[]
  showBoard?: boolean
  boardKey?: string
  busy?: boolean
  /** Live progress: stops reached, counting the boarding stop. */
  passed?: number
}>()

const emit = defineEmits<{
  toggleAlert: [alert: ServiceAlert]
  choose: [ms: number]
}>()

const { t } = useI18n()

const direction = computed(() => rideDirection(props.segment))

/** The rail is one bullet wide: longer names get the line's mode icon there and their bullet in the title. */
const RAIL_GLYPHS = 3
const bulletOnRail = computed(() => !!props.segment.lineName && props.segment.lineName.length <= RAIL_GLYPHS)
const bulletInTitle = computed(() => !!props.segment.lineName && !bulletOnRail.value && (props.segment.routeOptions?.length ?? 0) <= 1)

const stopsOpen = ref(props.passed != null)
watch(() => props.passed != null, live => {
  if (live) stopsOpen.value = true
})

function stopClass(index: number) {
  return props.passed != null && index < props.passed - 1 ? 'opacity-40' : ''
}
</script>

<template>
  <div class="relative pb-3">
    <LegCardSurface />
    <div class="absolute left-[22px] -translate-x-1/2 w-0.5 bottom-[-2px] h-[16px]" v-bind="segmentRail(segment)" />
    <div class="relative flex items-stretch pl-2">
      <div class="relative flex flex-col items-center justify-center w-7 shrink-0">
        <div
          class="absolute left-1/2 -translate-x-1/2 w-0.5 top-[-2px] h-[calc(50%+2px)]"
          :class="railAbove?.class"
          :style="railAbove?.style"
        />
        <div
          class="absolute left-1/2 -translate-x-1/2 w-0.5 top-1/2 bottom-[-2px]"
          v-bind="segmentRail(segment)"
        />
        <RouteBullet
          v-if="bulletOnRail"
          size="md"
          class="relative z-10"
          :label="segment.lineName"
          :color="segment.lineColor"
          :text-color="segment.lineTextColor"
        />
        <div
          v-else
          class="relative z-10 size-7 rounded-full flex items-center justify-center text-white shrink-0"
          :class="!segment.lineColor && (TRIP_MODE_COLORS[segment.mode as keyof typeof TRIP_MODE_COLORS] || 'bg-parchment-500')"
          :style="segment.lineColor ? {
            background: `#${segment.lineColor}`,
            color: segment.lineTextColor ? `#${segment.lineTextColor}` : '#fff',
          } : {}"
        >
          <component
            :is="getSegmentIcon(segment.mode, segment.routeType)"
            class="size-3.5"
          />
        </div>
      </div>
      <div class="flex-1 min-w-0 flex items-center gap-2 pt-3 pb-1.5 pl-6 pr-3.5">
      <div
        v-if="(segment.routeOptions?.length ?? 0) > 1"
        class="flex items-center gap-1 shrink-0"
      >
        <RouteBullet
          v-for="opt in (segment.routeOptions as { shortName?: string; color?: string; textColor?: string }[])"
          :key="opt.shortName"
          size="md"
          :label="opt.shortName"
          :color="opt.color"
          :text-color="opt.textColor"
        />
      </div>
      <ArrowRight
        v-if="(segment.routeOptions?.length ?? 0) > 1"
        class="size-3.5 text-muted-foreground shrink-0"
      />
      <RouteBullet
        v-if="bulletInTitle"
        size="md"
        class="shrink-0"
        :label="segment.lineName"
        :color="segment.lineColor"
        :text-color="segment.lineTextColor"
      />
      <span class="min-w-0 flex flex-col leading-tight">
        <span class="text-sm font-semibold text-foreground line-clamp-2">{{ direction.label }}</span>
        <span v-if="direction.toward" class="text-[11px] text-muted-foreground truncate">
          {{ t('directions.toward', { headsign: direction.toward }) }}
        </span>
      </span>
      <span
        v-if="segment.tripShortName"
        class="text-xs text-muted-foreground tabular-nums whitespace-nowrap shrink-0"
      >
        {{ t('directions.trainNumber', { number: segment.tripShortName }) }}
      </span>
      <RealtimeIndicator
        v-if="segment.realTimeData"
        :real-time="true"
        :delay="segment.delay"
        :color="segment.lineColor ? `#${segment.lineColor}` : undefined"
        class="ml-auto shrink-0"
      />
      </div>
    </div>
    <div class="relative pt-1.5 pb-3 pl-2 pr-3.5">
      <div
        class="absolute left-[22px] -translate-x-1/2 w-0.5 top-[-2px] bottom-[-2px]"
        v-bind="segmentRail(segment)"
      />
      <div class="space-y-2">
      <div v-if="segment.departureStop" class="relative flex transition-opacity" :class="stopClass(0)">
        <div class="flex flex-col items-center w-7 shrink-0">
          <div
            data-stop="0"
            class="mt-[5px] size-2.5 rounded-full shrink-0"
            v-bind="segmentRail(segment)"
          />
        </div>
        <div class="flex-1 min-w-0 flex items-start justify-between gap-3 pl-6">
          <div class="min-w-0">
            <div class="text-sm font-medium text-foreground leading-snug">
              {{ segment.departureStop.name }}
            </div>
            <div class="text-[11px] text-muted-foreground mt-px">
              {{ t('directions.leg.getOn') }}<span v-if="segment.departureStop.platformCode"> · {{ t('directions.leg.platform', { code: segment.departureStop.platformCode }) }}</span>
            </div>
            <BoardingHint
              v-if="segment.boardingPosition"
              class="mt-1"
              :position="segment.boardingPosition"
              :color="segment.lineColor"
            />
          </div>
          <div class="text-sm font-semibold tabular-nums shrink-0">
            {{ formatClock(new Date(segment.startTime)) }}
          </div>
        </div>
      </div>
      <div v-if="alerts?.length" class="relative flex">
        <div class="w-7 shrink-0" />
        <div class="flex-1 min-w-0 pl-6 space-y-1.5">
          <template
            v-for="alert in alerts ?? []"
            :key="alert.id"
          >
            <ServiceAlertRow
              :alert="alert"
              :when="null"
              :expanded="alert.id === openAlertId"
              @toggle="emit('toggleAlert', alert)"
            />
            <ServiceAlertCard
              v-if="alert.id === openAlertId"
              :alert="alert"
            />
          </template>
        </div>
      </div>
      <div v-if="showBoard" class="relative flex">
        <div class="w-7 shrink-0" />
        <div class="flex-1 min-w-0 pl-6">
          <DepartureBoard
            :key="boardKey"
            :cards="boardCards ?? []"
            :line-color="segment.lineColor"
            :line-text-color="segment.lineTextColor"
            :line-name="segment.lineName"
            :busy="busy"
            @choose="ms => emit('choose', ms)"
          />
        </div>
      </div>
      <Collapsible
        v-if="segment.intermediateStops?.length"
        v-model:open="stopsOpen"
        class="relative"
      >
        <CollapsibleTrigger data-stop-fold class="group/stops flex w-full cursor-pointer select-none">
          <div class="w-7 shrink-0" />
          <span class="ml-3.5 -mr-3.5 flex h-11 flex-1 items-center gap-2 border-y px-2.5 text-[13px] transition-colors group-hover/stops:bg-muted/40">
            <span class="font-medium text-foreground">{{ t('directions.leg.stops', { n: segment.intermediateStops.length }) }}</span>
            <span class="flex-1 text-left tabular-nums text-muted-foreground">{{ formatDurationLong(segment.duration) }}</span>
            <span class="flex size-6 items-center justify-center rounded-full bg-muted text-muted-foreground">
              <ChevronDownIcon class="size-3.5 transition-transform" :class="stopsOpen && 'rotate-180'" />
            </span>
          </span>
        </CollapsibleTrigger>
        <CollapsibleContent>
          <div class="pt-1.5 space-y-1">
            <div
              v-for="(stop, si) in (segment.intermediateStops as { id?: string; name: string; arrivalTime?: string }[])"
              :key="stop.id || stop.name"
              class="flex transition-opacity"
              :class="stopClass(si + 1)"
            >
              <div class="flex flex-col items-center w-7 shrink-0">
                <div
                  :data-stop="si + 1"
                  class="mt-[5px] size-1.5 rounded-full shrink-0"
                  v-bind="segmentRail(segment)"
                />
              </div>
              <div
                class="flex-1 min-w-0 flex items-center gap-2 pl-6 text-xs"
                :class="passed === si + 1 ? 'text-foreground font-medium' : 'text-muted-foreground'"
              >
                <span class="flex-1 truncate">{{ stop.name }}</span>
                <span v-if="stop.arrivalTime" class="text-[10px] tabular-nums shrink-0">
                  {{ formatClock(new Date(stop.arrivalTime)) }}
                </span>
              </div>
            </div>
          </div>
        </CollapsibleContent>
      </Collapsible>
      <div v-if="segment.arrivalStop" class="relative flex">
        <div class="flex flex-col items-center w-7 shrink-0">
          <div
            :data-stop="(segment.intermediateStops?.length ?? 0) + 1"
            class="mt-[5px] size-2.5 rounded-full shrink-0"
            v-bind="segmentRail(segment)"
          />
        </div>
        <div class="flex-1 min-w-0 flex items-start justify-between gap-3 pl-6">
          <div class="min-w-0">
            <div class="text-sm font-medium text-foreground leading-snug">
              {{ segment.arrivalStop.name }}
            </div>
            <div class="text-[11px] text-muted-foreground mt-px">
              {{ t('directions.leg.getOff') }}<span v-if="segment.arrivalStop.platformCode"> · {{ t('directions.leg.platform', { code: segment.arrivalStop.platformCode }) }}</span>
            </div>
          </div>
          <span class="text-sm font-semibold tabular-nums shrink-0">
            {{ formatClock(new Date(segment.endTime)) }}
          </span>
        </div>
      </div>
      <div class="flex">
        <div class="w-7 shrink-0" />
        <div class="flex flex-1 flex-wrap items-center gap-x-2 pl-6 text-xs text-muted-foreground">
          <span v-if="!segment.intermediateStops?.length" class="tabular-nums">{{ formatDurationLong(segment.duration) }}</span>
          <span v-if="segment.agencyName"><template v-if="!segment.intermediateStops?.length">· </template>{{ segment.agencyName }}</span>
          <slot />
        </div>
      </div>
      <div
        v-for="(alert, ai) in segment.transitDetails?.alerts ?? []"
        :key="ai"
        class="ml-[38px] flex gap-2 p-2 rounded-md text-xs"
        :class="alert.severity === 'severe'
          ? 'bg-destructive/10 text-destructive'
          : alert.severity === 'warning'
            ? 'bg-amber-50 dark:bg-amber-950/30 text-amber-600 dark:text-amber-400'
            : 'bg-muted text-muted-foreground'"
      >
        <AlertTriangleIcon class="size-3.5 shrink-0 mt-0.5" />
        <div>
          <div v-if="alert.headerText" class="font-medium">{{ alert.headerText }}</div>
          <div v-if="alert.descriptionText" class="mt-0.5 line-clamp-3">{{ alert.descriptionText }}</div>
        </div>
      </div>
      </div>
    </div>
  </div>
</template>
