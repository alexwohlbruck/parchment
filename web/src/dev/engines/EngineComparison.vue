<!--
  Ressel over the live MapLibre map, with a divider to drag between them. DEV ONLY.
  MapLibre keeps every gesture; Ressel follows its camera.
-->

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, shallowRef, useTemplateRef, watch } from 'vue'
import { XIcon, MoveHorizontalIcon } from 'lucide-vue-next'
import { api } from '@/lib/api'
import { loadRessel } from '@/lib/map/ressel/load-ressel'
import { mapEventBus } from '@/lib/event-bus'
import { ResselMapFacade } from '@/services/map/strategies/ressel-map-facade'
import { resselOptions } from '@/services/map/strategies/ressel-strategy'
import { useMapService } from '@/services/map/map.service'
import { useMapStore } from '@/stores/map/map.store'
import { useThemeStore } from '@/stores/theme.store'
import { comparingEngines } from './engine-comparison'
import { MapTheme, type MapSettings } from '@/types/map.types'

const mapService = useMapService()
const mapStore = useMapStore()
const themeStore = useThemeStore()
const host = useTemplateRef('host')
const ressel = shallowRef<ResselMapFacade | null>(null)
const split = ref(50)
const note = ref('Loading Ressel…')
let closed = false

function follow() {
  const map = mapService.mapStrategy?.mapInstance
  if (!map || !ressel.value) return
  ressel.value.jumpTo({
    center: map.getCenter(),
    zoom: map.getZoom(),
    bearing: map.getBearing(),
    pitch: map.getPitch(),
    padding: map.getPadding(),
  })
}

function options() {
  const settings: MapSettings = {
    ...mapStore.settings,
    theme: themeStore.isDark ? MapTheme.DARK : MapTheme.LIGHT,
  }
  return resselOptions(settings, `${api.defaults.baseURL}/proxy/barrelman`)
}

onMounted(async () => {
  const start = performance.now()
  try {
    const module = await loadRessel()
    if (closed) return
    const facade = new ResselMapFacade(host.value!, module, options())
    facade.on('load', () => {
      note.value = `Ressel, up in ${((performance.now() - start) / 1000).toFixed(1)} s`
      follow()
    })
    facade.on('error', ({ error }) => (note.value = `Ressel failed: ${error.message}`))
    ressel.value = facade
  } catch (error) {
    note.value = `Ressel did not load: ${(error as Error).message}`
  }
})

watch(
  () => [themeStore.isDark, mapStore.settings.mapStyle],
  () => void ressel.value?.engine?.setLook(options().look),
)

mapEventBus.on('move', follow)
onBeforeUnmount(() => {
  closed = true
  mapEventBus.off('move', follow)
  ressel.value?.remove()
})

function drag(event: PointerEvent) {
  if (!(event.currentTarget as HTMLElement).hasPointerCapture(event.pointerId)) return
  split.value = Math.min(Math.max((event.clientX / window.innerWidth) * 100, 2), 98)
}
</script>

<template>
  <div class="pointer-events-none fixed inset-0 z-[5]">
    <div ref="host" class="absolute inset-0" :style="{ clipPath: `inset(0 0 0 ${split}%)` }" />
    <div class="absolute inset-y-0 w-0.5 bg-white shadow" :style="{ left: `${split}%` }">
      <div
        class="pointer-events-auto absolute top-1/2 left-1/2 flex size-10 -translate-x-1/2 -translate-y-1/2 cursor-ew-resize touch-none items-center justify-center rounded-full bg-background shadow-lg"
        @pointerdown="($event.currentTarget as HTMLElement).setPointerCapture($event.pointerId)"
        @pointermove="drag"
      >
        <MoveHorizontalIcon class="size-5" />
      </div>
    </div>
    <div class="pointer-events-auto absolute bottom-6 left-1/2 flex -translate-x-1/2 items-center gap-2 rounded-full bg-background/95 px-3 py-1.5 text-xs shadow-lg">
      <span>MapLibre</span><span class="text-muted-foreground">|</span><span>{{ note }}</span>
      <button type="button" aria-label="Close" @click="comparingEngines = false"><XIcon class="size-4" /></button>
    </div>
  </div>
</template>
