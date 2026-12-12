<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import dayjs from 'dayjs'
import type { LocationHistorySegment } from '@server/types/location-history.types'
import { getModeIcon } from '@/components/directions/travel-mode-icons'
import { getTravelModeColor } from '@/lib/directions/travel-mode-colors'
import { formatDurationCompact } from '@/lib/time-format'
import { distancePrecision, segmentModeKey } from '@/lib/timeline/timeline-days'
import { rideSummary } from '@/lib/timeline/timeline-transit'
import { flightSummary } from '@/lib/timeline/timeline-flight'
import { useUnits } from '@/composables/useUnits'
import RouteBullet from '@/components/transit/bullets/RouteBullet.vue'

const props = defineProps<{
  segment: LocationHistorySegment
  /** YYYY-MM-DD of the day this row is listed under. */
  day: string
}>()

const { t } = useI18n()
const { formatDistance } = useUnits()

const distance = computed(() =>
  formatDistance(props.segment.distance, {
    precision: distancePrecision(props.segment.distance),
  }),
)

const ride = computed(() => rideSummary(props.segment))
const flight = computed(() => flightSummary(props.segment))
const ends = computed(() => ride.value ?? flight.value)

const title = computed(() =>
  ends.value
    ? t('timeline.ride.stations', { from: ends.value.from, to: ends.value.to })
    : t(`timeline.modes.${segmentModeKey(props.segment.mode)}`, { distance: distance.value }),
)

const ariaLabel = computed(() => {
  if (ride.value) return t('timeline.ride.label', { lines: ride.value.lines, from: ride.value.from, to: ride.value.to })
  if (flight.value) return t('timeline.flight.label', { from: flight.value.from, to: flight.value.to })
  return undefined
})

const showDistance = computed(() => !!ride.value || segmentModeKey(props.segment.mode) === 'flight')

const startLabel = computed(() => {
  const start = dayjs(props.segment.startTime)
  return start.format(start.format('YYYY-MM-DD') === props.day ? 'h:mm A' : 'ddd h:mm A')
})
</script>

<template>
  <li class="relative pl-6">
    <span
      class="absolute left-0 top-2 flex size-5 items-center justify-center rounded-full bg-background"
      aria-hidden="true"
    >
      <component
        :is="getModeIcon(segment.mode)"
        class="size-3.5"
        :style="{ color: getTravelModeColor(segment.mode) }"
      />
    </span>
    <div
      class="px-2 py-2"
      :aria-label="ariaLabel"
    >
      <div class="flex items-center gap-1.5 text-sm text-muted-foreground leading-snug">
        <template v-if="ride">
          <RouteBullet
            v-for="(leg, i) in ride.legs"
            :key="i"
            :label="leg.line.name"
            :color="leg.line.color"
            :text-color="leg.line.textColor"
            aria-hidden="true"
          />
        </template>
        <span class="min-w-0 truncate">{{ title }}</span>
      </div>
      <div class="text-xs text-muted-foreground/80 tabular-nums mt-0.5">
        {{ startLabel }} · {{ formatDurationCompact(segment.duration) }}<template v-if="showDistance"> · {{ distance }}</template>
      </div>
    </div>
  </li>
</template>
