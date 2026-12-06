<script setup lang="ts">
/**
 * "This time is a live prediction, not the timetable." Deliberately just an
 * icon: it answers where the number came from, not whether the vehicle is
 * running late. Pass `delay` to append how far off schedule it is — a caller
 * that already shows the scheduled time elsewhere should leave it off rather
 * than saying the same thing twice.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { WifiIcon } from 'lucide-vue-next'
import { DELAY_NOTICE_SEC, delayPhrase } from '@/lib/transit/transit-departures'

interface Props {
  realTime: boolean
  delay?: number // seconds, signed (+late / -early)
  color?: string // CSS color (e.g. "#4CAF50")
}

const props = withDefaults(defineProps<Props>(), {
  color: undefined,
  delay: undefined,
})

const { t } = useI18n()
const delayLabel = computed(() => delayPhrase(props.delay, t))

const isLate = computed(() => (props.delay ?? 0) >= DELAY_NOTICE_SEC)
</script>

<template>
  <span v-if="realTime" class="inline-flex items-center gap-1">
    <WifiIcon
      class="size-3 shrink-0 rotate-45"
      :style="color ? { color } : undefined"
      :class="!color && 'text-muted-foreground'"
    />
    <span
      v-if="delayLabel"
      class="text-[10px] font-medium leading-none whitespace-nowrap"
      :class="isLate ? 'text-red-600 dark:text-red-400' : 'text-sky-600 dark:text-sky-400'"
    >{{ delayLabel }}</span>
  </span>
</template>
