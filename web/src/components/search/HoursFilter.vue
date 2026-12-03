<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ClockIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { TimePicker } from '@/components/ui/time-picker'
import ResponsivePopover from '@/components/responsive/ResponsivePopover.vue'
import {
  WEEKDAY_LABELS,
  hoursFilterLabel,
  parseHoursFilter,
  serializeHoursFilter,
  type HoursFilterMode,
} from '@/lib/search/hours-filter'

const STEP_MINUTES = 5

const props = defineProps<{
  /** A serialized hours filter, or null when results aren't filtered by hours. */
  modelValue: string | null
  /** What a filter would leave of the current results. */
  preview: (value: string) => { matches: number; unlisted: number }
}>()

const emit = defineEmits<{ 'update:modelValue': [value: string | null] }>()

const open = ref(false)
const current = computed(() => parseHoursFilter(props.modelValue))

/** `any` is no filter at all. */
type Mode = HoursFilterMode | 'any'

const mode = ref<Mode>('any')
const day = ref<number | null>(null)
const time = ref('')

const MODES: { value: Mode; label: string }[] = [
  { value: 'any', label: 'Any time' },
  { value: 'now', label: 'Open now' },
  { value: 'at', label: 'Open at' },
  { value: 'until', label: 'Open until' },
]

/** The dial only has a row every few minutes; a time between them has nowhere to rest. */
function onDial(clock: string): string {
  const [hours, minutes] = clock.split(':').map(Number)
  const rounded = Math.round((hours * 60 + minutes) / STEP_MINUTES) * STEP_MINUTES % 1440
  return `${String(Math.floor(rounded / 60)).padStart(2, '0')}:${String(rounded % 60).padStart(2, '0')}`
}

function loadDraft() {
  const filter = current.value
  mode.value = filter?.mode ?? 'any'
  if (filter && filter.mode !== 'now') {
    day.value = filter.day === new Date().getDay() ? null : filter.day
    time.value = onDial(filter.time)
  } else {
    day.value = null
    time.value = `${String((new Date().getHours() + 1) % 24).padStart(2, '0')}:00`
  }
}

watch(open, isOpen => { if (isOpen) loadDraft() })

const draft = computed(() => {
  if (mode.value === 'any') return null
  return serializeHoursFilter(
    mode.value === 'now' ? { mode: 'now' } : { mode: mode.value, time: time.value, day: day.value },
  )
})

/** Every choice takes effect as it is made; closing the picker is all that's left to do. */
function commit() {
  emit('update:modelValue', draft.value)
}

function setMode(next: Mode) {
  mode.value = next
  commit()
}

function setDay(next: number | null) {
  day.value = next
  commit()
}

function setTime(next: string) {
  time.value = next
  commit()
}

/** "Today" at a time already gone means the next time the clock reads it. */
const isTomorrow = computed(() => {
  if (mode.value !== 'at' || day.value !== null) return false
  const now = new Date()
  const [hours, minutes] = time.value.split(':').map(Number)
  return hours * 60 + minutes < now.getHours() * 60 + now.getMinutes()
})

/** The next time the clock reads the dialled time, then the six days after it. */
const days = computed(() => {
  const first = new Date().getDay() + (isTomorrow.value ? 1 : 0)
  return Array.from({ length: 7 }, (_, offset) => {
    const weekday = (first + offset) % 7
    return offset === 0
      ? { value: null, label: isTomorrow.value ? 'Tomorrow' : 'Today' }
      : { value: weekday, label: WEEKDAY_LABELS[weekday] }
  })
})

const outcome = computed(() => {
  if (!open.value || !draft.value) return ''
  const { matches, unlisted } = props.preview(draft.value)
  return [
    matches ? `${matches} open` : 'None open',
    ...(unlisted ? [`${unlisted} don't list hours`] : []),
  ].join(' · ')
})
</script>

<template>
  <ResponsivePopover
    v-model:open="open"
    side="bottom"
    align="start"
    :side-offset="8"
    fit-content
    desktop-content-class="w-[22rem] p-0"
  >
    <template #trigger>
      <Button
        variant="outline"
        size="xs"
        class="rounded-full gap-1 bg-background"
        :class="current && 'border-primary/60 bg-primary/10 text-primary hover:bg-primary/15 hover:text-primary'"
      >
        <ClockIcon class="size-3.5" />
        <span>{{ current ? hoursFilterLabel(current) : 'Hours' }}</span>
      </Button>
    </template>

    <template #content>
      <div class="p-4 space-y-3">
        <div role="radiogroup" aria-label="Hours" class="grid grid-cols-4 gap-1 rounded-lg bg-muted p-1">
          <button
            v-for="option in MODES"
            :key="option.value"
            type="button"
            role="radio"
            :aria-checked="mode === option.value"
            class="h-9 rounded-md text-xs font-medium whitespace-nowrap transition-colors cursor-pointer"
            :class="mode === option.value
              ? 'bg-background text-foreground shadow-sm'
              : 'text-muted-foreground hover:text-foreground'"
            @click="setMode(option.value)"
          >
            {{ option.label }}
          </button>
        </div>

        <template v-if="mode === 'at' || mode === 'until'">
          <div role="radiogroup" aria-label="Day" class="flex gap-1">
            <button
              v-for="option in days"
              :key="option.label"
              type="button"
              role="radio"
              :aria-checked="day === option.value"
              class="h-8 rounded-full text-xs font-medium transition-colors cursor-pointer"
              :class="[
                option.value === null ? 'px-3.5' : 'flex-1',
                day === option.value
                  ? 'bg-primary text-primary-foreground'
                  : 'text-muted-foreground hover:bg-muted hover:text-foreground',
              ]"
              @click="setDay(option.value)"
            >
              {{ option.label }}
            </button>
          </div>

          <TimePicker :model-value="time" :step="STEP_MINUTES" @update:model-value="setTime" />
        </template>

        <p v-if="outcome" class="text-center text-xs text-muted-foreground tabular-nums">
          {{ outcome }}
        </p>
      </div>
    </template>
  </ResponsivePopover>
</template>
