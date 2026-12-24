<!-- Compare engines — DEV ONLY, rendered by the Developer settings page. -->

<script setup lang="ts">
import { useRouter } from 'vue-router'
import { SplitIcon } from 'lucide-vue-next'
import { SettingsSection, SettingsItem } from '@/components/settings'
import { Button } from '@/components/ui/button'
import { comparingEngines } from '@/dev/engines/engine-comparison'
import { useMapService } from '@/services/map/map.service'
import { useMapStore } from '@/stores/map/map.store'
import { MapEngine } from '@/types/map.types'

const router = useRouter()
const mapStore = useMapStore()
const { canUseResselEngine } = useMapService()

function compare() {
  comparingEngines.value = true
  router.push('/')
}
</script>

<template>
  <SettingsSection v-if="canUseResselEngine" id="engine-comparison" title="Compare engines">
    <SettingsItem
      title="Ressel over MapLibre"
      description="One camera, with a divider to drag between them. MapLibre must be the map in use."
      :icon="SplitIcon"
    >
      <Button size="sm" :disabled="mapStore.settings.engine !== MapEngine.MAPLIBRE" @click="compare">Open</Button>
    </SettingsItem>
  </SettingsSection>
</template>
