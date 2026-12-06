<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ClockIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { TimePicker } from '@/components/ui/time-picker'
import ResponsivePopover from '@/components/responsive/ResponsivePopover.vue'
import {
  hoursFilterLabel,
  parseHoursFilter,
  serializeHoursFilter,
  weekdayLabel,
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

const { t, locale } = useI18n()

const open = ref(false)
const current = computed(() => parseHoursFilter(props.modelValue))

const mode = ref<HoursFilterMode>('now')
const day = ref<number | null>(null)
const time = ref('')

const MODES: HoursFilterMode[] = ['now', 'at', 'until']

/** The dial only has a row every few minutes; a time between them has nowhere to rest. */
function onDial(clock: string): string {
  const [hours, minutes] = clock.split(':').map(Number)
  const rounded = Math.round((hours * 60 + minutes) / STEP_MINUTES) * STEP_MINUTES % 1440
  return `${String(Math.floor(rounded / 60)).padStart(2, '0')}:${String(rounded % 60).padStart(2, '0')}`
}

function loadDraft() {
  const filter = current.value
  mode.value = filter?.mode ?? 'now'
  if (filter && filter.mode !== 'now') {
    day.value = filter.day === new Date().getDay() ? null : filter.day
    time.value = onDial(filter.time)
  } else {
    day.value = null
    time.value = `${String((new Date().getHours() + 1) % 24).padStart(2, '0')}:00`
  }
}

watch(open, isOpen => { if (isOpen) loadDraft() })

const draft = computed(() => serializeHoursFilter(
  mode.value === 'now' ? { mode: 'now' } : { mode: mode.value, time: time.value, day: day.value },
))

function apply() {
  emit('update:modelValue', draft.value)
  open.value = false
}

function clear() {
  emit('update:modelValue', null)
  open.value = false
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
      ? { value: null, label: t(isTomorrow.value ? 'search.hours.tomorrow' : 'search.hours.today') }
      : { value: weekday, label: weekdayLabel(weekday, locale.value) }
  })
})

const outcome = computed(() => {
  if (!open.value) return ''
  const { matches, unlisted } = props.preview(draft.value)
  return [
    matches ? t('search.hours.preview.open', { count: matches }) : t('search.hours.preview.none'),
    ...(unlisted ? [t('search.hours.preview.noHours', { count: unlisted })] : []),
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
    desktop-content-class="w-[21rem] p-0"
  >
    <template #trigger>
      <Button
        variant="outline"
        size="xs"
        class="rounded-full gap-1 bg-background"
        :class="current && 'border-primary/60 bg-primary/10 text-primary hover:bg-primary/15 hover:text-primary'"
      >
        <ClockIcon class="size-3.5" />
        <span>{{ current ? hoursFilterLabel(current, t, locale) : t('search.hours.label') }}</span>
      </Button>
    </template>

    <template #content>
      <div class="p-4 space-y-3">
        <div role="radiogroup" :aria-label="t('search.hours.label')" class="grid grid-cols-3 gap-1 rounded-lg bg-muted p-1">
          <button
            v-for="option in MODES"
            :key="option"
            type="button"
            role="radio"
            :aria-checked="mode === option"
            class="h-9 rounded-md text-sm font-medium whitespace-nowrap transition-colors cursor-pointer"
            :class="mode === option
              ? 'bg-background text-foreground shadow-sm'
              : 'text-muted-foreground hover:text-foreground'"
            @click="mode = option"
          >
            {{ t(`search.hours.modes.${option}`) }}
          </button>
        </div>

        <template v-if="mode !== 'now'">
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
              @click="day = option.value"
            >
              {{ option.label }}
            </button>
          </div>

          <TimePicker v-model="time" :step="STEP_MINUTES" />
        </template>

        <div class="flex items-center gap-1 pt-1">
          <p class="flex-1 min-w-0 truncate text-xs text-muted-foreground tabular-nums">{{ outcome }}</p>
          <Button
            v-if="current"
            variant="ghost"
            size="sm"
            class="h-9 rounded-full px-3 text-muted-foreground"
            @click="clear"
          >
            {{ t('search.hours.clear') }}
          </Button>
          <Button size="sm" class="h-9 rounded-full px-5" @click="apply">{{ t('search.hours.apply') }}</Button>
        </div>
      </div>
    </template>
  </ResponsivePopover>
</template>
