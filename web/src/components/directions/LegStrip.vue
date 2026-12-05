<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeToRefs } from 'pinia'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { useTripWaypoints } from '@/composables/directions/useTripWaypoints'
import { legPick } from '@/lib/directions/leg-plan'
import { formatTimeRange } from '@/lib/directions/trip-display'
import { waypointLabel } from '@/lib/directions/waypoint-label'
import { WaypointType } from '@/types/directions.types'
import type { Place } from '@/types/place.types'
import WaypointNode from './trip/WaypointNode.vue'

const { t } = useI18n()
const store = useDirectionsStore()
const { legPlans, activeLeg, waypoints } = storeToRefs(store)

const stops = useTripWaypoints(() => ({
  waypoints: waypoints.value
    .filter(wp => wp.lngLat)
    .map((wp, i) => ({
      id: `wp-${i}`,
      coordinate: { lat: wp.lngLat!.lat, lng: wp.lngLat!.lng },
      type: WaypointType.STOP,
      name: waypointLabel(wp),
      place: wp.place as Place | undefined,
    })),
}))

const legs = computed(() => legPlans.value.map((plan, index) => {
  const pick = legPick(plan)
  const status = pick
    ? formatTimeRange(new Date(pick.startTime), new Date(pick.endTime))
    : plan.status === 'waiting'
      ? t('directions.legs.whenReady')
      : plan.status === 'failed'
        ? t('directions.noTrips')
        : t('directions.legs.planning')
  return { index, to: stops.value[index + 1], status, settled: !!pick }
}))
</script>

<template>
  <div class="-mx-3 flex gap-1.5 overflow-x-auto px-3 pb-0.5 [scrollbar-width:none]" role="tablist">
    <button
      v-for="leg in legs"
      :key="leg.index"
      type="button"
      role="tab"
      :aria-selected="leg.index === activeLeg"
      class="flex min-w-36 flex-1 basis-0 items-center gap-2 rounded-lg border px-2.5 py-2 text-left transition-colors"
      :class="leg.index === activeLeg
        ? 'border-foreground/15 bg-accent'
        : 'border-transparent bg-muted/50 hover:bg-muted'"
      @click="activeLeg = leg.index"
    >
      <WaypointNode v-if="leg.to" :waypoint="leg.to" size="bar" />
      <span class="min-w-0">
        <span class="block truncate text-sm font-medium leading-tight">{{ leg.to?.displayName }}</span>
        <span
          class="block truncate text-xs tabular-nums leading-tight"
          :class="leg.settled ? 'text-muted-foreground' : 'text-muted-foreground/70'"
        >{{ leg.status }}</span>
      </span>
    </button>
  </div>
</template>
