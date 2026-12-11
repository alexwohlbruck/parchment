<script setup lang="ts">
import { computed } from 'vue'
import dayjs from 'dayjs'
import { useI18n } from 'vue-i18n'
import { useUnits } from '@/composables/useUnits'
import { getTravelModeCssClass } from '@/lib/directions/travel-mode-colors'
import SegmentIcon from '@/components/directions/SegmentIcon.vue'
import { formatDurationParts } from '@/lib/time-format'
import { badgeLeading, badgeWidth, tripBarScale } from '@/lib/directions/trip-bar-scale'
import RouteBullet from '@/components/transit/bullets/RouteBullet.vue'
import WaypointNode from '@/components/directions/trip/WaypointNode.vue'
import type { TripWaypointDisplay } from '@/composables/directions/useTripWaypoints'
import { canonicalMode } from '@/lib/directions/travel-mode'

interface BarSegment {
  id?: string
  mode: string
  startTime: Date | string
  endTime?: Date | string
  duration: number
  distance?: number
  waitSeconds?: number
  legIndex?: number
  lineName?: string
  lineColor?: string | null
  lineTextColor?: string | null
  routeType?: string
}

const props = defineProps<{
  segments: BarSegment[]
  /** Where x = 0 falls on the clock. */
  timelineStart: Date | string
  pxPerMinute: number
  /** Caps drawn as the timeline's waypoint icons, which take `inset` px clear of the rides at each end. */
  waypoints?: TripWaypointDisplay[]
  inset?: number
  /** The live marker's x: what lies past it is veiled, and bullets slide clear of it. */
  marker?: number | null
}>()

const { t } = useI18n()
const { formatDistance } = useUnits()

const startMs = computed(() => dayjs(props.timelineStart).valueOf())

const endOf = (segment: BarSegment) =>
  dayjs(segment.endTime ?? dayjs(segment.startTime).add(segment.duration, 'second')).valueOf()

const x = computed(() => {
  const end = Math.max(startMs.value, ...props.segments.map(endOf))
  return tripBarScale(props.segments, startMs.value, end, ((end - startMs.value) / 60000) * props.pxPerMinute, props.inset)
})

function segLeft(segment: BarSegment) {
  return x.value(dayjs(segment.startTime).valueOf())
}

function segEnd(segment: BarSegment) {
  return x.value(endOf(segment))
}

function segW(segment: BarSegment) {
  return Math.max(x.value(dayjs(segment.startTime).valueOf() + segment.duration * 1000) - segLeft(segment), 4)
}

/** A wait shorter than this stays part of its walk. */
const MIN_WAIT_SEC = 30

// A walking-only trip draws its walk as a ride; otherwise walks are a dashed track and waits the bare hairline.
const isWalkingOnly = computed(() => props.segments.length > 0 && props.segments.every(s => s.mode === 'walking'))

const walkSpans = computed(() => {
  if (isWalkingOnly.value) return []
  return props.segments.flatMap(seg => {
    if (seg.mode !== 'walking' || seg.duration <= 0) return []
    const from = dayjs(seg.startTime).valueOf()
    const waitSec = seg.waitSeconds ?? 0
    const walkSec = waitSec >= MIN_WAIT_SEC ? seg.duration - waitSec : seg.duration
    const left = x.value(from)
    const width = x.value(from + walkSec * 1000) - left
    return width > 0.5 ? [{ left, width }] : []
  })
})

const WALK_DASH = 'linear-gradient(to right, hsl(var(--muted-foreground) / 0.5) 50%, transparent 0) 0 0 / 6px 100% repeat-x'

function tooltip(segment: BarSegment): string {
  const duration = formatDurationParts(segment.duration).parts.map(p => `${p.value}${p.unit}`).join(' ')
  const distance = segment.distance ? formatDistance(segment.distance) : ''
  const mode = t(`directions.modes.${canonicalMode(segment.mode)}`)
  return `${mode}: ${duration}${distance ? `, ${distance}` : ''}`
}

/** Cap positions: the start, then the end of every leg between waypoints. */
const caps = computed(() => {
  const segs = props.segments
  if (!segs.length) return []
  const positions = [segLeft(segs[0])]
  segs.forEach((seg, i) => {
    if (segs[i + 1]?.legIndex === seg.legIndex) return
    positions.push(Math.max(segEnd(seg), segLeft(seg) + segW(seg)))
  })
  return positions
})

/** The end caps sit centred in the inset, clear of the first and last ride. */
function capX(pos: number, i: number) {
  const half = (props.inset ?? 0) / 2
  return i === 0 ? pos - half : i === caps.value.length - 1 ? pos + half : pos
}

const rides = computed(() =>
  props.segments
    .filter(segment => segment.mode !== 'walking' || isWalkingOnly.value)
    .map(segment => {
      const left = segLeft(segment)
      const width = segW(segment)
      return { segment, left, width, badgeLeft: badgeLeading(left, left + width, badgeWidth(segment), props.marker) }
    }),
)
</script>

<template>
  <div class="relative isolate h-7 flex items-center">
    <div class="absolute inset-x-0 h-px top-1/2 -translate-y-1/2 bg-border/30" />

    <div
      v-for="(span, i) in walkSpans"
      :key="`walk-${i}`"
      data-walk
      class="absolute top-1/2 h-0.5 -translate-y-1/2"
      :style="{ left: `${span.left}px`, width: `${span.width}px`, background: WALK_DASH }"
    />

    <div
      v-for="(ride, i) in rides"
      :key="`ride-${ride.segment.id ?? i}`"
      data-bar
      class="absolute top-1/2 h-1.5 -translate-y-1/2 rounded-full"
      :class="!ride.segment.lineColor && getTravelModeCssClass(ride.segment.mode)"
      :style="{
        left: `${ride.left}px`,
        width: `${ride.width}px`,
        ...(ride.segment.lineColor ? { background: `#${ride.segment.lineColor}` } : {}),
      }"
      :title="tooltip(ride.segment)"
    />

    <template v-if="waypoints?.length !== caps.length">
      <div
        v-for="(pos, i) in caps.slice(1, -1)"
        :key="`cap-${i}`"
        class="absolute top-1/2 -translate-y-1/2 -translate-x-1/2 size-2 rounded-full bg-background border-[1.5px] border-primary"
        :style="{ left: `${pos}px` }"
      />
      <div
        v-for="(pos, i) in caps.length > 1 ? [caps[0], caps.at(-1)] : caps"
        :key="`end-${i}`"
        class="absolute top-1/2 -translate-y-1/2 -translate-x-1/2 size-2.5 rounded-full bg-background border-[1.5px] border-muted-foreground"
        :style="{ left: `${pos}px` }"
      />
    </template>

    <div
      v-if="marker != null"
      class="pointer-events-none absolute inset-y-0 -right-3 bg-background/55"
      :style="{ left: `${marker}px` }"
    />

    <template v-for="(ride, i) in rides" :key="`badge-${ride.segment.id ?? i}`">
      <div
        v-if="ride.badgeLeft != null"
        class="absolute top-1/2 -translate-y-1/2 flex"
        :style="{ left: `${ride.badgeLeft}px` }"
        :title="tooltip(ride.segment)"
      >
        <RouteBullet
          v-if="ride.segment.mode === 'transit' && ride.segment.lineName"
          :label="ride.segment.lineName"
          :color="ride.segment.lineColor ?? undefined"
          :text-color="ride.segment.lineTextColor ?? undefined"
        />
        <SegmentIcon
          v-else
          size="sm"
          class="depth-raised"
          :mode="ride.segment.mode"
          :route-type="ride.segment.routeType"
          :line-color="ride.segment.lineColor"
          :color-class="getTravelModeCssClass(ride.segment.mode)"
        />
      </div>
    </template>

    <template v-if="waypoints?.length === caps.length">
      <WaypointNode
        v-for="(pos, i) in caps"
        :key="`wp-${i}`"
        :waypoint="waypoints[i]"
        size="bar"
        class="absolute top-1/2 -translate-y-1/2 -translate-x-1/2"
        :style="{ left: `${capX(pos, i)}px` }"
      />
    </template>
    <slot />
  </div>
</template>
