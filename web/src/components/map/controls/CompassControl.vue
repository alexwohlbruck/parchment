<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { Button } from '@/components/ui/button'
import { useMapService } from '@/services/map/map.service'
import { useMapCamera } from '@/composables/map/useMapCamera'
import { useMapStore } from '@/stores/map/map.store'
import { ControlVisibility, MapEngine } from '@/types/map.types'
import CompassIcon from './CompassIcon.vue'
import CompassRoseIcon from './CompassRoseIcon.vue'

const mapService = useMapService()
const mapStore = useMapStore()
const { controlSettings, settings } = storeToRefs(mapStore)

const onChart = computed(() =>
  settings.value.mapStyle === 'chart' && settings.value.engine === MapEngine.MAPLIBRE && settings.value.basemap === 'standard',
)
const { camera, onCameraMove, compassTransform } = useMapCamera()

const isDragging = ref(false)
const startX = ref(0)
const startY = ref(0)
const startBearing = ref(0)
const startPitch = ref(0)

const isVisible = computed(() => {
  const setting = controlSettings.value.compass
  if (setting === ControlVisibility.ALWAYS) return true
  if (setting === ControlVisibility.NEVER) return false
  // WHILE_ROTATING: show if currently rotated/pitched OR recently was rotating
  return (
    mapService.isRotatedOrPitched.value || mapService.isCurrentlyRotating.value
  )
})

function onDragStart(e: MouseEvent) {
  isDragging.value = true
  startX.value = e.clientX
  startY.value = e.clientY
  startBearing.value = camera.value.bearing
  startPitch.value = camera.value.pitch

  window.addEventListener('mousemove', onDrag)
  window.addEventListener('mouseup', onDragEnd)
}

// mousemove outpaces the display; one jumpTo per frame is all it can show.
let dragRaf = 0
let pendingBearing = 0
let pendingPitch = 0
function onDrag(e: MouseEvent) {
  if (!isDragging.value) return

  const deltaX = e.clientX - startX.value
  const deltaY = e.clientY - startY.value

  pendingBearing = startBearing.value + deltaX * 0.5
  pendingPitch = Math.max(0, Math.min(85, startPitch.value - deltaY * 0.5))

  if (dragRaf) return
  dragRaf = requestAnimationFrame(() => {
    dragRaf = 0
    if (!isDragging.value) return
    mapService.jumpTo({
      bearing: pendingBearing,
      pitch: pendingPitch,
    })
  })
}

function onDragEnd() {
  isDragging.value = false
  if (dragRaf) cancelAnimationFrame(dragRaf)
  dragRaf = 0
  window.removeEventListener('mousemove', onDrag)
  window.removeEventListener('mouseup', onDragEnd)
  // Match the native rotate-gesture behavior: snap to north / city grid on release.
  mapService.snapRotation()
}

onMounted(() => {
  mapService.on('move', onCameraMove)
})

onUnmounted(() => {
  mapService.off('move', onCameraMove)
  window.removeEventListener('mousemove', onDrag)
  window.removeEventListener('mouseup', onDragEnd)
})
</script>

<template>
  <transition name="fade">
    <Button
      v-if="isVisible"
      variant="outline"
      size="icon-md"
      class="rounded-md"
      @click="mapService.resetNorth()"
      @mousedown.prevent="onDragStart"
      :class="{ 'cursor-grab': !isDragging, 'cursor-grabbing': isDragging }"
    >
      <CompassRoseIcon v-if="onChart" class="size-7" :style="{ transform: compassTransform }" />
      <CompassIcon v-else class="size-5" :style="{ transform: compassTransform }" />
    </Button>
  </transition>
</template>

<style scoped>
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s ease;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
