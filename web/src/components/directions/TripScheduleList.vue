<script setup lang="ts">
import { tickIntervalsFor, timeAxisTicks } from '@/lib/directions/trip-time-axis'
import { computed, ref, onMounted, onUnmounted, nextTick, watch } from 'vue'
import dayjs from 'dayjs'
import type { TripsResponse } from '@/types/directions.types'
import TripScheduleRow from './TripScheduleRow.vue'
import TripSections from './TripSections.vue'
import { useOpenTrip } from '@/composables/directions/useOpenTrip'
import { useTripListAdvice } from '@/composables/directions/useTripAdvice'
import CrossoverTip from './CrossoverTip.vue'
import { byRank } from '@/lib/directions/trip-display'

interface Props {
  trips: TripsResponse
  /** Height (px) of the pinned controls above; the time axis docks below it. */
  stickyTop?: number
  /** Head each trip type with its own section. */
  grouped?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  stickyTop: 0,
})

const MIN_PX_PER_MIN = 1.5
const MAX_PX_PER_MIN = 50

const containerRef = ref<HTMLElement | null>(null)
const containerWidth = ref(360)
const sidebarWidth = ref(0)

let observer: ResizeObserver | null = null

const scrollRef = ref<HTMLElement | null>(null)
const scrollLeft = ref(0)

function onScroll() {
  scrollLeft.value = scrollRef.value?.scrollLeft ?? 0
}

function updateWidth() {
  if (containerRef.value) {
    containerWidth.value = containerRef.value.clientWidth
    const sidebars = containerRef.value.querySelectorAll('[data-sidebar]')
    let maxW = 0
    sidebars.forEach(el => {
      maxW = Math.max(maxW, (el as HTMLElement).scrollWidth)
    })
    if (maxW > 0) sidebarWidth.value = maxW
  }
}

onMounted(() => {
  nextTick(() => updateWidth())
  observer = new ResizeObserver(updateWidth)
  if (containerRef.value) observer.observe(containerRef.value)
})

watch(() => props.trips, () => {
  sidebarWidth.value = 0
  if (scrollRef.value) scrollRef.value.scrollLeft = 0
  scrollLeft.value = 0
  nextTick(() => updateWidth())
})

onUnmounted(() => {
  observer?.disconnect()
})

const sortedTrips = computed(() => byRank(props.trips.trips))

const actualStart = computed(() => {
  const starts = props.trips.trips.flatMap(t => t.segments.map(s => new Date(s.startTime).getTime()))
  const apiStart = new Date(props.trips.earliestStart).getTime()
  return new Date(Math.min(apiStart, ...starts))
})

const actualEnd = computed(() => {
  const ends = props.trips.trips.flatMap(t => t.segments.map(s => new Date(s.endTime ?? new Date(s.startTime).getTime() + s.duration * 1000).getTime()))
  const apiEnd = new Date(props.trips.latestEnd).getTime()
  return new Date(Math.max(apiEnd, ...ends))
})

const timelineStart = computed(() => dayjs(actualStart.value))
const dataMinutes = computed(() => Math.max(dayjs(actualEnd.value).diff(timelineStart.value, 'minute', true), 1))

const barAreaWidth = computed(() => containerWidth.value - sidebarWidth.value)

const fitMinutes = computed(() => {
  const durations = sortedTrips.value
    .map(t => t.summary.totalDuration / 60)
    .sort((a, b) => a - b)

  if (durations.length <= 1) return dataMinutes.value

  const longest = durations[durations.length - 1]
  const secondLongest = durations[durations.length - 2]

  if (longest / Math.max(secondLongest, 0.5) > 2) {
    return Math.min(secondLongest * 1.3, dataMinutes.value)
  }

  return dataMinutes.value
})

const pxPerMinute = computed(() => {
  const target = fitMinutes.value + Math.max(2, fitMinutes.value * 0.1)
  const ideal = barAreaWidth.value / target
  return Math.max(MIN_PX_PER_MIN, Math.min(MAX_PX_PER_MIN, ideal))
})

const timelineWidth = computed(() => {
  const fullRange = dataMinutes.value + Math.max(2, dataMinutes.value * 0.1)
  return fullRange * pxPerMinute.value
})

const timeTicks = computed(() => {
  const contentMinutes = timelineWidth.value / pxPerMinute.value
  const visibleMinutes = Math.max(contentMinutes, barAreaWidth.value / pxPerMinute.value)
  return timeAxisTicks(
    timelineStart.value,
    visibleMinutes,
    pxPerMinute.value,
    tickIntervalsFor(barAreaWidth.value / pxPerMinute.value),
  )
})

const { openTrip } = useOpenTrip(() => props.trips.request)
const advice = useTripListAdvice(() => props.trips.trips)
</script>

<template>
  <div ref="containerRef" class="min-w-0">
    <CrossoverTip v-if="advice.crossover" :tip="advice.crossover" class="mt-2" />
    <!-- Time axis — opaque so suggestions are fully hidden as they scroll
         under it, docked just below the pinned controls. It sits outside the
         horizontal scroller (which would capture its vertical stickiness) and
         mirrors that scroller's offset instead.

         z above the trip caps (z-20) so rows are fully hidden under it, but
         below the pinned controls (z-30). -->
    <div
      class="sticky z-[25] pt-2 pb-1 border-b border-border/40 bg-background"
      :style="{ top: `calc(var(--sheet-sticky-top, 0px) + ${stickyTop}px)` }"
    >
      <!-- Ticks are positioned from the bar column's origin, so the track is
           offset by the sidebar and then panned with the rows. It spans the
           full width: once scrolled, bars reach the panel's left edge too. -->
      <div class="relative h-7 overflow-hidden">
        <div
          class="absolute inset-0"
          :style="{ transform: `translateX(${sidebarWidth - scrollLeft}px)` }"
        >
          <template v-for="tick in timeTicks" :key="tick.time">
            <div
              class="absolute bottom-0"
              :class="tick.isLabel ? 'h-2 border-l' : 'h-1.5 border-l border-border/60'"
              :style="{ left: `${tick.position}px` }"
            />
            <span
              v-if="tick.isLabel"
              class="absolute top-0 -translate-x-1/2 text-[10px] font-medium text-muted-foreground tabular-nums font-mono whitespace-nowrap -tracking-[0.02em]"
              :style="{ left: `${tick.position}px` }"
            >
              {{ tick.time }}
            </span>
          </template>
        </div>
      </div>
    </div>

    <!-- The timeline outruns the panel whenever a trip is longer than the
         fitted range, so the rows pan horizontally. Bottom padding gives the
         entrance transform room before overflow clips it. -->
    <div
      ref="scrollRef"
      class="trip-scroll overflow-x-auto overflow-y-hidden overscroll-x-contain pb-3 -mb-3"
      @scroll.passive="onScroll"
    >
      <div
        :style="{
          minWidth: sortedTrips.length
            ? `${timelineWidth + sidebarWidth}px`
            : undefined,
        }"
      >
        <TripSections :trips="trips.trips" :advice="advice" :grouped="grouped" v-slot="{ trip, status, sectioned }">
          <TripScheduleRow
            :trip="trip"
            :status="status"
            :timeline-start="timelineStart.toDate()"
            :px-per-minute="pxPerMinute"
            :sidebar-width="sidebarWidth"
            :bar-area-width="barAreaWidth"
            :hide-type="sectioned"
            @click="openTrip"
          />
        </TripSections>
      </div>
    </div>
  </div>
</template>

<style scoped>
.trip-scroll {
  scrollbar-width: none;
}
.trip-scroll::-webkit-scrollbar {
  display: none;
}
</style>
