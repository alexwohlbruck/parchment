<script setup lang="ts">
import { computed, type Component } from 'vue'
import { useI18n } from 'vue-i18n'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { toggleMode, type PickableMode } from '@/lib/directions/mode-selection'
import type { SelectedMode } from '@/types/trip.types'
import type { TravelTime } from '@/lib/directions/mode-estimates'
import { MODE_ICONS } from './travel-mode-icons'
import TravelTimeLabel from './TravelTimeLabel.vue'

const props = defineProps<{
  /** Each mode's travel time, shown under its icon when given. */
  travelTimes?: Partial<Record<SelectedMode, TravelTime>> | null
}>()

const { t } = useI18n()
const store = useDirectionsStore()

const modes: { mode: PickableMode; icon: Component; label: string }[] = [
  { mode: 'walking', icon: MODE_ICONS.walking, label: 'directions.tripModes.walking' },
  { mode: 'biking', icon: MODE_ICONS.biking, label: 'directions.tripModes.cycling' },
  { mode: 'transit', icon: MODE_ICONS.transit, label: 'directions.tripModes.transit' },
  { mode: 'driving', icon: MODE_ICONS.driving, label: 'directions.tripModes.driving' },
]

const everyMode = computed(() => store.modeSelection.length === 0)

const toggle = (mode: PickableMode) => store.setModeSelection(toggleMode(store.modeSelection, mode))

const option = 'flex min-w-0 grow basis-0 items-center justify-center rounded-sm px-1 transition-all duration-150 hover:text-foreground active:translate-y-px focus-visible:outline-hidden focus-visible:ring-1 focus-visible:ring-inset focus-visible:ring-ring'
const on = 'bg-background text-foreground depth'
</script>

<template>
  <div
    class="flex w-full items-stretch gap-0.5 rounded-md bg-muted p-1 text-muted-foreground"
    role="group"
    :aria-label="t('directions.tripModes.filter')"
  >
    <button
      type="button"
      :class="[option, everyMode && on, travelTimes ? 'flex-col gap-1 py-1.5' : 'h-8']"
      :aria-pressed="everyMode"
      :title="t('directions.tripModes.all')"
      :aria-label="t('directions.tripModes.all')"
      @click="store.setModeSelection([])"
    >
      <component :is="MODE_ICONS.multi" class="size-5" />
      <TravelTimeLabel v-if="travelTimes" :time="travelTimes.multi ?? { state: 'unknown' }" />
    </button>

    <div class="my-1.5 w-px shrink-0 bg-border" />

    <button
      v-for="{ mode, icon, label } in modes"
      :key="mode"
      type="button"
      :class="[
        option,
        store.modeSelection.includes(mode) && on,
        travelTimes ? 'flex-col gap-1 py-1.5' : 'h-8',
        props.travelTimes?.[mode]?.state === 'none' && 'opacity-40',
      ]"
      :aria-pressed="store.modeSelection.includes(mode)"
      :title="t(label)"
      :aria-label="t(label)"
      @click="toggle(mode)"
    >
      <component :is="icon" class="size-5" />
      <TravelTimeLabel v-if="travelTimes" :time="travelTimes[mode] ?? { state: 'unknown' }" />
    </button>
  </div>
</template>
