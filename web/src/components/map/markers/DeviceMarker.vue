<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { SmartphoneIcon, TabletIcon } from 'lucide-vue-next'
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
  TooltipProvider,
} from '@/components/ui/tooltip'
import MapMarker from './MapMarker.vue'
import { mapEventBus } from '@/lib/event-bus'
import { formatTimeAgo } from '@/lib/time-format'
import { MARKER_LIVE_PLATE_SIZE } from '@/lib/map-marker'
import { isReportFresh } from '@/lib/devices/devices'
import { categoryMarkerPaint } from '@/services/place/place-colors'
import { useAccentMarkerPaint } from '@/composables/map/useAccentMarkerPaint'
import { useLocationClock } from '@/composables/friends/useLocationClock'
import { useThemeStore } from '@/stores/theme.store'
import type { DeviceFormFactor } from '@/types/devices.types'

const props = defineProps<{
  deviceId: string
  formFactor: DeviceFormFactor
  name: string | null
  updatedAt: Date
}>()

const { t } = useI18n()
const themeStore = useThemeStore()
const accentPaint = useAccentMarkerPaint()
const now = useLocationClock()

const fresh = computed(() => isReportFresh(props.updatedAt, now.value.getTime()))
const paint = computed(() =>
  fresh.value ? accentPaint.value : categoryMarkerPaint('default', themeStore.isDark),
)
const label = computed(() => props.name || t(`friends.devices.kind.${props.formFactor}Title`))
const timeAgo = computed(() => formatTimeAgo(props.updatedAt, t, { now: now.value }))

function handleClick() {
  mapEventBus.emit('click:device-marker', { deviceId: props.deviceId })
}
</script>

<template>
  <TooltipProvider>
    <Tooltip>
      <TooltipTrigger asChild>
        <MapMarker
          class="cursor-pointer"
          :paint="paint"
          :size="MARKER_LIVE_PLATE_SIZE"
          :muted="!fresh"
          :aria-label="label"
          @click="handleClick"
        >
          <component :is="formFactor === 'tablet' ? TabletIcon : SmartphoneIcon" />
        </MapMarker>
      </TooltipTrigger>
      <TooltipContent side="top" :sideOffset="12">
        <div class="flex flex-col gap-0.5">
          <p class="font-semibold text-sm">{{ label }}</p>
          <p class="text-xs text-muted-foreground">
            {{ fresh ? t('general.updated') : t('general.lastSeen') }} {{ timeAgo }}
          </p>
        </div>
      </TooltipContent>
    </Tooltip>
  </TooltipProvider>
</template>
