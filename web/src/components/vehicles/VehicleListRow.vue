<script setup lang="ts">
import { Card } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import {
  MapPinOffIcon,
  MoreVerticalIcon,
  CrosshairIcon,
  NavigationIcon,
  CheckIcon,
  SettingsIcon,
} from 'lucide-vue-next'
import { getVehicleIcon } from '@/components/directions/travel-mode-icons'
import { VEHICLE_TYPE_LABELS, vehicleDisplayName } from '@/lib/transit/vehicle-mode-mapping'
import type { UserVehicle } from '@/types/trip.types'

defineProps<{
  vehicle: UserVehicle
  /** Where it was last seen, already phrased; absent for a vehicle with no location. */
  locationLabel?: string
  locationFresh?: boolean
}>()

defineEmits<{
  open: []
  centerOnMap: []
  setLocation: []
  activate: []
  manage: []
}>()
</script>

<template>
  <Card class="overflow-hidden">
    <div class="flex items-center pr-3 hover:bg-muted/50 transition-colors">
      <button
        type="button"
        class="flex flex-1 min-w-0 items-center gap-3 px-3 py-2.5 text-left"
        @click="$emit('open')"
      >
        <div
          class="flex size-10 shrink-0 items-center justify-center rounded-full"
          :class="locationLabel ? 'bg-foreground' : 'bg-muted'"
        >
          <component
            :is="getVehicleIcon(vehicle.type)"
            class="size-5"
            :class="locationLabel ? 'text-background' : 'text-muted-foreground'"
          />
        </div>
        <div class="flex-1 min-w-0">
          <p class="text-sm font-semibold truncate leading-tight" :class="!locationLabel && 'text-muted-foreground'">
            {{ vehicleDisplayName(vehicle) }}
          </p>
          <template v-if="locationLabel">
            <p class="text-xs text-muted-foreground truncate leading-tight">
              {{ VEHICLE_TYPE_LABELS[vehicle.type] || vehicle.type }}
              <template v-if="vehicle.energyType"> &middot; {{ vehicle.energyType }}</template>
            </p>
            <div class="flex items-center gap-1.5 mt-0.5">
              <div
                class="size-1.5 rounded-full shrink-0"
                :class="locationFresh ? 'bg-forest-500' : 'bg-muted-foreground/50'"
              />
              <span class="text-[11px] text-muted-foreground truncate">{{ locationLabel }}</span>
            </div>
          </template>
          <div v-else class="flex items-center gap-1.5 mt-0.5">
            <MapPinOffIcon class="size-3 text-muted-foreground/60" />
            <span class="text-[11px] text-muted-foreground/60">No location set</span>
          </div>
        </div>
      </button>

      <DropdownMenu>
        <DropdownMenuTrigger as-child>
          <Button variant="ghost" size="icon" class="size-7 shrink-0" :aria-label="$t('general.more')">
            <MoreVerticalIcon class="size-3.5" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem v-if="locationLabel" @click="$emit('centerOnMap')">
            <NavigationIcon class="size-4" />
            Show on map
          </DropdownMenuItem>
          <DropdownMenuItem @click="$emit('setLocation')">
            <CrosshairIcon class="size-4" />
            Set location
          </DropdownMenuItem>
          <DropdownMenuItem v-if="!vehicle.isActive" @click="$emit('activate')">
            <CheckIcon class="size-4" />
            Set as active
          </DropdownMenuItem>
          <DropdownMenuSeparator />
          <DropdownMenuItem @click="$emit('manage')">
            <SettingsIcon class="size-4" />
            Manage vehicles
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  </Card>
</template>
