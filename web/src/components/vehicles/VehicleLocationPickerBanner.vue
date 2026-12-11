<script setup lang="ts">
import { storeToRefs } from 'pinia'
import { useVehiclesStore } from '@/stores/vehicles.store'
import { useVehicleLocationPicker } from '@/composables/vehicles/useVehicleLocationPicker'
import { vehicleDisplayName } from '@/lib/transit/vehicle-mode-mapping'
import { Button } from '@/components/ui/button'
import { MapPinIcon, XIcon } from 'lucide-vue-next'
import { computed } from 'vue'
import MapCrosshair from '@/components/map/placement/MapCrosshair.vue'
import { usePlacementCrosshair } from '@/composables/map/useMapCrosshair'

const vehiclesStore = useVehiclesStore()
const { pickingVehicle } = storeToRefs(vehiclesStore)
const { cancel, pickAt } = useVehicleLocationPicker()
const crosshair = usePlacementCrosshair(computed(() => !!pickingVehicle.value))

function pickAtCrosshair() {
  const target = crosshair.target.value
  if (target) pickAt(target.lngLat)
}
</script>

<template>
  <Transition
    enter-active-class="transition duration-200 ease-out"
    enter-from-class="-translate-y-full opacity-0"
    enter-to-class="translate-y-0 opacity-100"
    leave-active-class="transition duration-150 ease-in"
    leave-from-class="translate-y-0 opacity-100"
    leave-to-class="-translate-y-full opacity-0"
  >
    <div
      v-if="pickingVehicle"
      class="pointer-events-auto absolute top-3 left-1/2 -translate-x-1/2 z-50 flex flex-col gap-2 rounded-xl border bg-background/95 backdrop-blur-sm px-4 py-2.5 shadow-lg"
    >
      <div class="flex items-center gap-3">
        <MapPinIcon class="size-4 text-primary shrink-0" />
        <span class="text-sm font-medium whitespace-nowrap">
          Click to set location for
          <strong>{{ vehicleDisplayName(pickingVehicle) }}</strong>
        </span>
        <Button
          variant="ghost"
          size="icon"
          class="size-6 shrink-0"
          :aria-label="$t('general.cancel')"
          @click="cancel()"
        >
          <XIcon class="size-3.5" />
        </Button>
      </div>
      <MapCrosshair
        v-if="crosshair.enabled.value"
        :container="crosshair.container.value"
        :point="crosshair.target.value?.point ?? null"
        :label="$t('lookout.trackers.setLocation')"
        @place="pickAtCrosshair"
      />
    </div>
  </Transition>
</template>
