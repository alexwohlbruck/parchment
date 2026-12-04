<script setup lang="ts">
import type { LegSegment } from '@/lib/guidance/leg-navigation'
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowRight, ChevronDown, SignalLow, SignalZero } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import RouteBullet from '@/components/transit/bullets/RouteBullet.vue'
import { formatClock } from '@/lib/directions/trip-display'
import { formatDurationCompact } from '@/lib/time-format'
import { minutesUntil, type TransitStage } from '@/lib/guidance/transit-progress'
import type { RideCertainty } from '@/lib/guidance/ride-estimator'
import { afterRide } from '@/lib/guidance/after-ride'
import { alightText, departureText } from '@/lib/guidance/transit-stage-text'
import AfterRide from './AfterRide.vue'
import RealtimeIndicator from '@/components/transit/departures/RealtimeIndicator.vue'
import BoardingHint from '@/components/transit/trip/BoardingHint.vue'
import { waitWalkSeconds } from '@/lib/transit/station/boarding'
import { STALE_POSITION_MS, type Approach } from '@/lib/guidance/vehicle-approach'
import { useDistanceLabel } from '@/composables/guidance/useDistanceLabel'

const props = defineProps<{
  stage: TransitStage
  segments: LegSegment[]
  nowMs: number
  certainty?: RideCertainty
  busy?: boolean
  noLaterRun?: boolean
  /** A recovery is being worked out or offered below, so the fallback actions stand back. */
  recovering?: boolean
  /** Another card leads, so the wait shrinks to one line. */
  compact?: boolean
  /** The other runs are listed below. */
  picking?: boolean
  /** Where the awaited vehicle is, when the feed places it. */
  approach?: (Approach & { segmentIndex: number }) | null
  metric?: boolean
}>()
defineEmits<{ nextRun: []; anotherWay: []; alight: []; pickRun: [] }>()
const { t } = useI18n()

const segment = computed(() => props.segments[props.stage.segmentIndex])

const line = computed(() => segment.value?.lineName ?? '')
const toward = computed(() => segment.value?.directionLabel || segment.value?.headsign || segment.value?.lineLongName)

const waitSeconds = computed(() => {
  const stage = props.stage, position = segment.value?.boardingPosition
  return stage.kind === 'wait' && position ? waitWalkSeconds(position, stage.departureMs, props.nowMs) : null
})

const distanceLabel = useDistanceLabel(() => !!props.metric)
const AT_STOP_METERS = 60

const whereabouts = computed(() => {
  const { stage, approach } = props
  if (stage.kind !== 'wait' || !approach || approach.passed || approach.segmentIndex !== stage.segmentIndex) return null
  if (props.nowMs - approach.atMs > STALE_POSITION_MS) return null
  if (approach.meters < AT_STOP_METERS) return t('guidance.transit.vehicleAtStop')
  return t('guidance.transit.vehicleAway', { distance: distanceLabel(approach.meters) })
})

const countdown = computed(() => {
  const stage = props.stage
  return stage.kind === 'wait' ? departureText(stage.departureMs, props.nowMs, t) : null
})

const ride = computed(() => {
  const stage = props.stage
  if (stage.kind !== 'riding') return null
  const headline = alightText(stage, t)
  const stops = t('guidance.transit.stopsLeft', { n: stage.stopsLeft }, stage.stopsLeft)
  const minutes = minutesUntil(stage.arrivalMs, props.nowMs)
  return {
    headline,
    urgent: stage.stopsLeft === 1,
    detail: stage.alighting ? null : minutes != null ? `${stops} · ${formatDurationCompact(minutes * 60)}` : stops,
    next: stage.stopsLeft > 1 ? t('guidance.transit.nextStop', { stop: stage.nextStop }) : stage.alight,
    after: afterRide(props.segments, stage.segmentIndex),
  }
})
</script>

<template>
  <div class="flex flex-col gap-2.5">
    <div v-if="stage.kind === 'wait' || stage.kind === 'riding'" class="flex items-center gap-2 min-w-0">
      <RouteBullet
        size="md"
        class="shrink-0"
        :label="line"
        :color="segment?.lineColor"
        :text-color="segment?.lineTextColor"
      />
      <template v-if="toward">
        <ArrowRight class="size-3.5 shrink-0 text-muted-foreground" />
        <span class="truncate text-sm font-medium">{{ toward }}</span>
      </template>
      <span v-if="compact && countdown" class="ml-auto shrink-0 text-base font-semibold tabular-nums">
        {{ countdown }}
      </span>
      <span v-else-if="whereabouts" class="ml-auto shrink-0 text-sm text-muted-foreground tabular-nums">
        {{ whereabouts }}
      </span>
    </div>

    <template v-if="stage.kind === 'wait' && !compact">
      <div class="font-display-heavy text-[28px] leading-none">{{ countdown }}</div>
      <button
        class="flex items-center gap-1.5 text-left text-sm text-muted-foreground"
        :aria-expanded="picking"
        :aria-label="t('guidance.transit.otherRuns')"
        @click="$emit('pickRun')"
      >
        <span class="truncate">{{ t('guidance.transit.from', { stop: stage.stop }) }} · {{ formatClock(new Date(stage.departureMs)) }}</span>
        <RealtimeIndicator :real-time="!!segment?.realTimeData" :delay="segment?.delay" class="shrink-0" />
        <ChevronDown class="ml-auto size-4 shrink-0 transition-transform" :class="picking && 'rotate-180'" />
      </button>
      <BoardingHint
        v-if="segment?.boardingPosition"
        :position="segment.boardingPosition"
        :color="segment.lineColor"
        :wait-seconds="waitSeconds"
      />
    </template>

    <template v-else-if="ride">
      <div
        class="font-display-heavy text-[28px] leading-none"
        :class="ride.urgent && 'text-primary'"
      >
        {{ ride.headline }}
      </div>
      <div class="flex justify-between gap-3 text-sm text-muted-foreground tabular-nums">
        <span class="truncate">{{ ride.next }}</span>
        <span class="flex shrink-0 items-center gap-1.5">
          <component
            :is="certainty === 'uncertain' ? SignalZero : SignalLow"
            v-if="ride.detail && certainty && certainty !== 'live'"
            class="size-3.5"
            role="img"
            :aria-label="t('guidance.transit.estimated')"
          />
          {{ ride.detail }}
        </span>
      </div>
      <AfterRide class="border-t pt-3" :after="ride.after" @alight="$emit('alight')" />
    </template>

    <template v-else-if="stage.kind === 'missed-vehicle'">
      <div>
        <div class="text-lg font-medium leading-snug">{{ t('guidance.transit.missedVehicle', { line }) }}</div>
        <div v-if="!recovering && noLaterRun" class="text-sm text-muted-foreground">{{ t('guidance.transit.noLaterRun') }}</div>
      </div>
      <div v-if="!recovering" class="flex gap-2">
        <Button class="h-12 flex-1 rounded-full" :disabled="busy || noLaterRun" @click="$emit('nextRun')">
          {{ line ? t('guidance.transit.nextLine', { line }) : t('guidance.transit.nextDeparture') }}
        </Button>
        <Button variant="secondary" class="h-12 flex-1 rounded-full" @click="$emit('anotherWay')">
          {{ t('guidance.transit.anotherRoute') }}
        </Button>
      </div>
    </template>

    <template v-else-if="stage.kind === 'missed-stop'">
      <div>
        <div class="text-lg font-medium leading-snug">{{ t('guidance.transit.missedStop', { stop: stage.alight }) }}</div>
        <div class="text-sm text-muted-foreground">{{ t('guidance.transit.missedStopHint') }}</div>
      </div>
      <Button variant="secondary" class="h-12 rounded-full" @click="$emit('anotherWay')">
        {{ t('guidance.transit.anotherRoute') }}
      </Button>
    </template>
  </div>
</template>
