<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Check } from 'lucide-vue-next'
import RouteBullet from '@/components/transit/bullets/RouteBullet.vue'
import { formatClock } from '@/lib/directions/trip-display'
import { formatDurationCompact } from '@/lib/time-format'
import { reachWord } from '@/lib/directions/trip-advice-status'
import type { RunChoice } from '@/lib/guidance/run-choices'

const props = defineProps<{ choices: RunChoice[]; loading: boolean; nowMs: number; stopNames: ReadonlyMap<string, string> }>()
const emit = defineEmits<{ choose: [choice: RunChoice] }>()
const { t } = useI18n()

/** Some runs let the rider off elsewhere, so the time at the door is what tells the rows apart. */
const byDoor = computed(() => props.choices.some(c => c.exit))
const rows = computed(() => props.choices.map(choice => ({ choice, hint: reachWord(choice.reach, t) ?? spareWord(choice.spareSec) })))

function spareWord(sec: number) {
  return { word: t('directions.advice.status.spare', { minutes: Math.floor(sec / 60) }), tone: 'text-muted-foreground' }
}
const lead = (ms: number) => formatDurationCompact(Math.max(0, (ms - props.nowMs) / 1000))
const clock = (ms: number) => formatClock(new Date(ms))

function title({ candidate, doorMs }: RunChoice) {
  return byDoor.value && doorMs != null ? t('guidance.transit.getThere', { time: clock(doorMs) }) : lead(candidate.departureMs)
}

function detail({ candidate, arrivalMs, exit }: RunChoice) {
  const parts = [clock(candidate.departureMs)]
  if (exit) parts.push(t('guidance.transit.offAtWalk', { stop: props.stopNames.get(exit.stop) ?? '', minutes: Math.round(exit.walkSec / 60) }))
  else if (arrivalMs && !byDoor.value) parts.push(t('guidance.transit.arrivesAt', { time: clock(arrivalMs) }))
  return parts.join(' · ')
}

function pick(choice: RunChoice) {
  if (!choice.booked) emit('choose', choice)
}
</script>

<template>
  <div class="flex flex-col">
    <button
      v-for="{ choice, hint } in rows"
      :key="choice.candidate.tripId"
      class="-mx-2 flex h-14 items-center gap-3 rounded-xl px-2 text-left transition-colors hover:bg-accent active:bg-accent"
      :aria-current="choice.booked || undefined"
      @click="pick(choice)"
    >
      <RouteBullet size="md" class="shrink-0" :label="choice.candidate.line" :color="choice.candidate.color" :text-color="choice.candidate.textColor" />
      <div class="min-w-0 flex-1">
        <div class="text-sm font-medium tabular-nums" :class="{ 'text-primary': choice.soonest }">{{ title(choice) }}</div>
        <div class="truncate text-xs text-muted-foreground tabular-nums">{{ detail(choice) }}</div>
      </div>
      <span v-if="hint" class="shrink-0 text-sm font-medium" :class="hint.tone">{{ hint.word }}</span>
      <Check v-if="choice.booked" class="size-4 shrink-0 text-primary" />
    </button>
    <div v-if="!rows.length" class="py-3 text-sm text-muted-foreground">
      {{ loading ? t('guidance.transit.loadingRuns') : t('guidance.transit.noOtherRuns') }}
    </div>
  </div>
</template>
