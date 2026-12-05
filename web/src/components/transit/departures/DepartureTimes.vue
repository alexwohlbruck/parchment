<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import RealtimeIndicator from '@/components/transit/departures/RealtimeIndicator.vue'
import { useOpenDeparture } from '@/composables/transit/useOpenDeparture'
import type { BoardDeparture } from '@/lib/transit/transit-departures'

const props = defineProps<{
  departures: BoardDeparture[]
  format: (departure: BoardDeparture) => string
  feedId?: string
  /** The smaller, muted run of times after the first few. */
  muted?: boolean
  /** Draws the first time as leaving now. */
  firstSoon?: boolean
}>()

const { t } = useI18n()
const openDeparture = useOpenDeparture()
</script>

<template>
  <div class="flex items-center">
    <template v-for="(dep, i) in departures" :key="i">
      <span
        v-if="muted && dep.dayLabel"
        class="text-[10px] text-muted-foreground rounded bg-muted px-1.5 py-0.5"
      >{{ dep.dayLabel }}</span>
      <span v-else-if="i > 0" class="text-muted-foreground" :class="muted ? 'text-[10px]' : 'text-xs'">,</span>
      <button
        type="button"
        class="tabular-nums rounded-sm underline-offset-2 hover:underline"
        :class="[
          muted ? 'text-xs text-muted-foreground hover:text-foreground' : 'text-sm',
          firstSoon && i === 0 && 'text-green-600 dark:text-green-400 font-medium',
        ]"
        :title="t('place.transit.followRun')"
        @click="openDeparture(props.feedId, dep)"
      >{{ format(dep) }}</button>
      <RealtimeIndicator v-if="dep.realTime" :real-time="true" :delay="dep.delay" class="shrink-0" />
    </template>
    <slot />
  </div>
</template>
