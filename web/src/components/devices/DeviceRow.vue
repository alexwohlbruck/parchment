<script setup lang="ts">
import { toRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { Card } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { BatteryChargingIcon, MapPinIcon, MoreVerticalIcon, RefreshCwIcon, TrashIcon } from 'lucide-vue-next'
import { useDevice } from '@/composables/devices/useDevice'
import type { DeviceView } from '@/lib/devices/devices'
import DeviceDisc from './DeviceDisc.vue'

const props = defineProps<{ device: DeviceView }>()
const emit = defineEmits<{ open: []; showOnMap: [] }>()

const { t } = useI18n()
const { name, fresh, lastReportAgo, updating, battery, locate, remove } = useDevice(
  toRef(props, 'device'),
)
</script>

<template>
  <Card class="overflow-hidden">
    <div class="flex items-center pr-3 hover:bg-muted/50 transition-colors">
      <button
        type="button"
        class="flex flex-1 min-w-0 items-center gap-3 px-3 py-2.5 text-left"
        @click="$emit('open')"
      >
        <DeviceDisc :form-factor="device.formFactor" :fresh="fresh" :battery="battery" />
        <div class="flex-1 min-w-0">
          <p class="text-sm font-semibold truncate leading-tight">{{ name }}</p>
          <p class="flex items-center gap-1 text-xs text-muted-foreground truncate leading-tight mt-0.5">
            <template v-if="device.isPrimary">{{ t('friends.devices.primary') }} &middot;</template>
            <template v-if="updating">
              <Spinner class="size-3" />
              {{ t('friends.devices.updating') }}
            </template>
            <template v-else>{{ lastReportAgo ?? t('friends.devices.noLocation') }}</template>
          </p>
        </div>
      </button>

      <span
        v-if="battery != null"
        class="flex items-center gap-0.5 text-xs text-muted-foreground tabular-nums mr-1"
      >
        <BatteryChargingIcon v-if="device.location?.batteryCharging" class="size-3.5 text-forest-500" />
        {{ t('friends.devices.battery', { n: battery }) }}
      </span>

      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button variant="ghost" size="icon" class="size-7 shrink-0" :label="t('general.more')">
            <MoreVerticalIcon class="size-3.5" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem :disabled="!device.location" @click="emit('showOnMap')">
            <MapPinIcon class="size-4" />
            {{ t('friends.devices.showOnMap') }}
          </DropdownMenuItem>
          <DropdownMenuItem :disabled="updating" @click="locate">
            <RefreshCwIcon class="size-4" />
            {{ t('friends.devices.update') }}
          </DropdownMenuItem>
          <DropdownMenuItem class="text-destructive" @click="remove">
            <TrashIcon class="size-4" />
            {{ t('friends.devices.remove') }}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  </Card>
</template>
