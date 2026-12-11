<script setup lang="ts">
import { computed, onUnmounted, shallowRef, watch } from 'vue'
import { MapPinIcon } from 'lucide-vue-next'
import type { LngLat } from 'maplibre-gl'
import { useMapService } from '@/services/map/map.service'
import { mapEventBus } from '@/lib/event-bus'
import { edgeHint, type Point } from '@/lib/map-marker'
import { useVisibleMapRect } from '@/composables/map/useVisibleMapRect'

const { lngLat } = defineProps<{ lngLat: LngLat | null }>()
const emit = defineEmits<{ select: [] }>()

const EDGE_INSET = 36

const mapService = useMapService()

const { container, rect: visibleArea } = useVisibleMapRect()

const point = shallowRef<Point | null>(null)
const reproject = () => {
  point.value = lngLat ? mapService.project(lngLat) : null
}
watch([() => lngLat, container], reproject, { immediate: true })
mapEventBus.on('move', reproject)
onUnmounted(() => mapEventBus.off('move', reproject))

const hint = computed(() =>
  point.value ? edgeHint(point.value, visibleArea.value, EDGE_INSET) : null,
)

const color = computed(() =>
  container.value ? mapService.mapStrategy?.selectedMarkerColor() : undefined,
)
</script>

<template>
  <Teleport v-if="container" :to="container">
    <Transition
      enter-active-class="transition-opacity duration-150"
      leave-active-class="transition-opacity duration-150"
      enter-from-class="opacity-0"
      leave-to-class="opacity-0"
    >
      <button
        v-if="hint"
        type="button"
        :aria-label="$t('map.returnToPlace')"
        class="group absolute left-0 top-0 z-10 size-11 -ml-[22px] -mt-[22px] will-change-transform"
        :style="{ transform: `translate3d(${hint.x}px, ${hint.y}px, 0)` }"
        @click="emit('select')"
      >
        <span
          class="absolute inset-0"
          :style="{ transform: `rotate(${hint.angle}rad)` }"
        >
          <span
            class="absolute -right-1 top-1/2 size-3 -mt-1.5 rotate-45 rounded-[2px] bg-white shadow-md"
          />
        </span>
        <span
          class="relative flex size-full items-center justify-center rounded-full border-[3px] border-white shadow-md transition-[scale] group-active:scale-95"
          :style="{ backgroundColor: color }"
        >
          <MapPinIcon class="size-5 text-white" />
        </span>
      </button>
    </Transition>
  </Teleport>
</template>
