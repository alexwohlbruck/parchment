<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ClockIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group'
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
}>()

const emit = defineEmits<{ 'update:modelValue': [value: string | null] }>()

const open = ref(false)
const current = computed(() => parseHoursFilter(props.modelValue))

const mode = ref<HoursFilterMode>('now')
const day = ref<number | null>(null)
const time = ref('')

const MODES: { value: HoursFilterMode; label: string }[] = [
  { value: 'now', label: 'Open now' },
  { value: 'at', label: 'Open at' },
  { value: 'until', label: 'Open until' },
]

const days = computed(() => {
  const today = new Date().getDay()
  return Array.from({ length: 7 }, (_, offset) => {
    const weekday = (today + offset) % 7
    return offset === 0
      ? { value: null, label: 'Today' }
      : { value: weekday, label: WEEKDAY_LABELS[weekday] }
  })
})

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

function apply() {
  emit('update:modelValue', serializeHoursFilter(
    mode.value === 'now' ? { mode: 'now' } : { mode: mode.value, time: time.value, day: day.value },
  ))
  open.value = false
}

function clear() {
  emit('update:modelValue', null)
  open.value = false
}
</script>

<template>
  <ResponsivePopover
    v-model:open="open"
    side="bottom"
    align="start"
    :side-offset="8"
    fit-content
    desktop-content-class="w-80 p-0"
  >
    <template #trigger>
      <Button
        variant="outline"
        size="xs"
        class="rounded-full gap-1 bg-background"
        :class="current && 'border-primary text-primary'"
      >
        <ClockIcon class="size-3.5" />
        <span>{{ current ? hoursFilterLabel(current) : 'Hours' }}</span>
      </Button>
    </template>

    <template #content>
      <div class="p-4 space-y-4">
        <ToggleGroup
          type="single"
          :model-value="mode"
          class="grid grid-cols-3 gap-1"
          @update:model-value="v => v && (mode = v as HoursFilterMode)"
        >
          <ToggleGroupItem
            v-for="option in MODES"
            :key="option.value"
            :value="option.value"
            variant="outline"
            class="h-10 w-full text-xs data-[state=on]:bg-primary data-[state=on]:text-primary-foreground"
          >
            {{ option.label }}
          </ToggleGroupItem>
        </ToggleGroup>

        <div v-if="mode !== 'now'" class="space-y-2">
          <div class="grid grid-cols-7 gap-1">
            <Button
              v-for="option in days"
              :key="option.label"
              :variant="day === option.value ? 'default' : 'outline'"
              class="h-10 px-0 text-xs"
              @click="day = option.value"
            >
              {{ option.label }}
            </Button>
          </div>

          <TimePicker v-model="time" :step="STEP_MINUTES" />
        </div>

        <div class="flex gap-2">
          <Button v-if="current" variant="outline" class="h-11 flex-1 text-xs" @click="clear">
            Clear
          </Button>
          <Button class="h-11 flex-1 text-sm" @click="apply">Done</Button>
        </div>
      </div>
    </template>
  </ResponsivePopover>
</template>
