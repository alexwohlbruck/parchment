<script setup lang="ts">
import '@/styles/map-canvas.css'
import { computed, onMounted, onUnmounted, onActivated, useTemplateRef, watch, nextTick } from 'vue'
import { useMapStore } from '@/stores/map/map.store'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { useMapService } from '@/services/map/map.service'
import { setMarkerComponents } from '@/services/map/marker-components'
import { markerComponents } from '@/components/map/markers/marker-component-map'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { MapEngine } from '@/types/map.types'
import { IntegrationId } from '@/types/integrations.types'

import ContextMenu from '@/components/map/ContextMenu.vue'
import MapLoading from '@/components/map/MapLoading.vue'
import MapboxFallback from '@/components/map/MapboxFallback.vue'
import VehicleLocationPickerBanner from '@/components/vehicles/VehicleLocationPickerBanner.vue'

setMarkerComponents(markerComponents)

const mapService = useMapService()
const mapStore = useMapStore()
const integrationsStore = useIntegrationsStore()

const mapContainer = useTemplateRef<HTMLElement>('mapContainer')
/** Whether this canvas has had its map; the map itself is the service's, which may close it. */
let started = false

const props = defineProps<{
  pipSwapped: boolean
}>()

const mapControlsVisibility = computed(() =>
  props.pipSwapped ? 'hidden' : 'visible',
)

// Computed properties for map state
const isLoadingIntegrations = computed(() => {
  return !integrationsStore.integrationsReady
})

const shouldShowMapboxFallback = computed(() => {
  // Only show fallback if integrations are ready, we're using Mapbox, and Mapbox is available but not configured
  return (
    integrationsStore.integrationsReady &&
    mapStore.settings.engine === MapEngine.MAPBOX &&
    integrationsStore.isMapboxAvailableButNotConfigured
  )
})

const canInitializeMapContainer = computed(() => {
  // We can initialize the map container as soon as integrations are ready
  return integrationsStore.integrationsReady
})

const shouldShowMap = computed(() => {
  // Show the map if integrations are ready and we're not showing the Mapbox fallback
  return integrationsStore.integrationsReady && !shouldShowMapboxFallback.value
})

/** A map waiting on its engine's code (see initializeMap). */
let starting: Promise<unknown> | null = null

function startMap(container: HTMLElement) {
  const result = mapService.initializeMap(container, mapStore.settings.engine)
  // Only counts as started if initialization was successful
  const adopt = (strategy: MapStrategy | null) => {
    if (!strategy) return
    started = true
    // Ensure map is properly sized after initialization
    nextTick(() => {
      mapService.resize()
    })
  }
  if (result instanceof Promise) {
    const pending = result.then(strategy => {
      if (starting === pending) starting = null
      adopt(strategy)
    })
    starting = pending
  } else {
    starting = null
    adopt(result)
  }
}

onMounted(() => {
  // Set the map container reference immediately when component mounts
  if (mapContainer.value) {
    mapService.setMapContainer(mapContainer.value)
  }

  // Watch for integrations to be ready and then initialize map
  watch(
    [() => canInitializeMapContainer.value],
    ([canInit]) => {
      if (canInit && mapContainer.value && !started && !starting) {
        startMap(mapContainer.value)
      }
    },
    { immediate: true },
  )
  
  // Watch for Mapbox integration changes and refresh map
  watch(
    () => integrationsStore.integrationConfigurations,
    (newConfigs, oldConfigs) => {
      if (mapStore.settings.engine !== MapEngine.MAPBOX) return
      if (!mapContainer.value) return
      
      const newMapbox = (Array.isArray(newConfigs) ? newConfigs : [])
        .find(c => c.integrationId === IntegrationId.MAPBOX)
      const oldMapbox = (Array.isArray(oldConfigs) ? oldConfigs : [])
        .find(c => c.integrationId === IntegrationId.MAPBOX)
      
      // Refresh if Mapbox config changed
      if (JSON.stringify(newMapbox) !== JSON.stringify(oldMapbox)) {
        // Destroy existing map and reset local reference
        mapService.destroy()
        started = false
        
        // Reinitialize if we can
        startMap(mapContainer.value)
      }
    },
    { deep: true },
  )
})

// Handle component activation when kept alive (e.g., after sign in)
onActivated(() => {
  // Ensure map container is properly sized when component is reactivated
  nextTick(() => {
    if (started) {
      mapService.resize()
    }
  })
})

onUnmounted(() => {
  mapService.destroy()
})

// Resize the map when street view pip is swapped. We are accounting for the transition animation.
watch(
  () => props.pipSwapped,
  () => {
    if (props.pipSwapped) {
      const start = performance.now()
      const step = () => {
        mapService.resize()
        if (performance.now() - start < 300) requestAnimationFrame(step)
      }
      requestAnimationFrame(step)
    } else {
      setTimeout(() => {
        mapService.resize()
      }, 0)
    }
  },
)
</script>

<template>
  <!-- Always render the map container, but conditionally show content -->
  <div ref="mapContainer" class="w-full h-full">
    <!-- Show loading state while integrations are loading -->
    <MapLoading v-if="isLoadingIntegrations" />

    <!-- Show Mapbox fallback if Mapbox is selected but not configured -->
    <MapboxFallback v-else-if="shouldShowMapboxFallback" />
  </div>

  <!-- Context menu is always available -->
  <ContextMenu v-if="shouldShowMap" />
  <VehicleLocationPickerBanner v-if="shouldShowMap" />
</template>

<style>
.mapboxgl-control-container {
  visibility: v-bind(mapControlsVisibility);
}
</style>
