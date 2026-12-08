<script setup lang="ts">
import { computed, ref, toRaw, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Switch } from '@/components/ui/switch'
import { PlusIcon, XIcon, CopyIcon } from 'lucide-vue-next'
import TimeButton from './TimeButton.vue'
import {
  WEEKDAYS,
  type Weekday,
  type WeekSchedule,
  DEFAULT_INTERVAL,
  emptyWeek,
  nextInterval,
  parseOpeningHours,
  serializeOpeningHours,
} from '@/lib/quick-edit/opening-hours-editor'

const props = defineProps<{
  modelValue?: string
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const { t } = useI18n()

const initial = parseOpeningHours(props.modelValue ?? '')
/** Values outside the structured subset are edited as raw text, never rewritten. */
const rawMode = ref(initial === null)
const week = ref<WeekSchedule>(initial ?? emptyWeek())
/** What this field last wrote, so its own echo isn't mistaken for a prefill. */
let lastEmitted = props.modelValue ?? ''
/** The schedule to bring back when 24/7 is switched off. */
let beforeAlwaysOpen: WeekSchedule | null = null

const DAY_LABEL_KEYS: Record<Weekday, string> = {
  Mo: 'quickEdit.hours.mo',
  Tu: 'quickEdit.hours.tu',
  We: 'quickEdit.hours.we',
  Th: 'quickEdit.hours.th',
  Fr: 'quickEdit.hours.fr',
  Sa: 'quickEdit.hours.sa',
  Su: 'quickEdit.hours.su',
}

const alwaysOpen = computed(
  () => !rawMode.value && serializeOpeningHours(week.value) === '24/7',
)

function emitValue(value: string) {
  lastEmitted = value
  emit('update:modelValue', value)
}

function publish() {
  emitValue(serializeOpeningHours(week.value))
}

function weekdaysOnly(): WeekSchedule {
  const next = emptyWeek()
  for (const day of WEEKDAYS.slice(0, 5)) next[day].intervals = [DEFAULT_INTERVAL]
  return next
}

function setAlwaysOpen(on: boolean) {
  if (on) {
    beforeAlwaysOpen = structuredClone(toRaw(week.value))
    week.value = parseOpeningHours('24/7')!
  } else {
    week.value = beforeAlwaysOpen ?? weekdaysOnly()
    beforeAlwaysOpen = null
  }
  publish()
}

function parts(day: Weekday, index: number): [string, string] {
  const [from = '', to = ''] = week.value[day].intervals[index].split('-')
  return [from, to]
}

function setPart(day: Weekday, index: number, part: 0 | 1, time: string) {
  const current = parts(day, index)
  current[part] = time
  week.value[day].intervals[index] = current.join('-')
  publish()
}

function addInterval(day: Weekday) {
  const intervals = week.value[day].intervals
  intervals.push(nextInterval(intervals))
  publish()
}

function removeInterval(day: Weekday, index: number) {
  week.value[day].intervals.splice(index, 1)
  publish()
}

function copyToAll(day: Weekday) {
  const source = week.value[day].intervals
  for (const other of WEEKDAYS) week.value[other].intervals = [...source]
  publish()
}

// An external prefill (element load, brand apply) replaces local state
watch(
  () => props.modelValue ?? '',
  (value) => {
    if (value === lastEmitted) return
    lastEmitted = value
    const parsed = parseOpeningHours(value)
    rawMode.value = parsed === null
    if (parsed) week.value = parsed
  },
)
</script>

<template>
  <div v-if="rawMode" class="space-y-1">
    <Input
      :model-value="modelValue ?? ''"
      :placeholder="t('quickEdit.hours.rawPlaceholder')"
      class="font-mono text-xs"
      @update:model-value="emitValue(String($event))"
    />
    <p class="text-xs text-muted-foreground">{{ t('quickEdit.hours.rawNote') }}</p>
  </div>

  <div v-else class="space-y-2">
    <label class="flex cursor-pointer items-center justify-between">
      <span class="text-sm">{{ t('quickEdit.hours.alwaysOpen') }}</span>
      <Switch :model-value="alwaysOpen" @update:model-value="setAlwaysOpen" />
    </label>

    <div v-if="!alwaysOpen" class="space-y-0.5">
      <div
        v-for="day in WEEKDAYS"
        :key="day"
        class="group flex items-start gap-2 py-0.5"
      >
        <span class="w-8 shrink-0 text-xs leading-7 text-muted-foreground">
          {{ t(DAY_LABEL_KEYS[day]) }}
        </span>

        <div class="flex min-w-0 flex-1 flex-wrap items-center gap-x-2 gap-y-1">
          <span
            v-for="(interval, index) in week[day].intervals"
            :key="index"
            class="flex h-7 items-center gap-1"
          >
            <TimeButton
              :model-value="parts(day, index)[0]"
              @update:model-value="setPart(day, index, 0, $event)"
            />
            <span class="text-xs text-muted-foreground">–</span>
            <TimeButton
              :model-value="parts(day, index)[1]"
              closing
              @update:model-value="setPart(day, index, 1, $event)"
            />
            <button
              type="button"
              class="flex size-6 items-center justify-center rounded-md text-muted-foreground/60 transition-colors hover:bg-accent hover:text-foreground"
              :aria-label="t('quickEdit.hours.removeInterval')"
              @click="removeInterval(day, index)"
            >
              <XIcon class="size-3" />
            </button>
          </span>

          <span
            v-if="!week[day].intervals.length"
            class="text-xs leading-7 text-muted-foreground/70"
          >
            {{ t('quickEdit.hours.closed') }}
          </span>
        </div>

        <div
          class="flex h-7 shrink-0 items-center gap-0.5 transition-opacity"
          :class="{ 'hover-reveal': week[day].intervals.length > 0 }"
        >
          <Button
            variant="ghost"
            size="icon"
            class="size-6 text-muted-foreground"
            :title="t('quickEdit.hours.addInterval')"
            :aria-label="t('quickEdit.hours.addInterval')"
            @click="addInterval(day)"
          >
            <PlusIcon class="size-3" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            class="size-6 text-muted-foreground"
            :class="!week[day].intervals.length && 'invisible'"
            :title="t('quickEdit.hours.copyToAll')"
            :aria-label="t('quickEdit.hours.copyToAll')"
            @click="copyToAll(day)"
          >
            <CopyIcon class="size-3" />
          </Button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
@media (hover: hover) {
  .hover-reveal:not(:focus-within) {
    opacity: 0;
  }
  .group:hover .hover-reveal {
    opacity: 1;
  }
}
</style>
