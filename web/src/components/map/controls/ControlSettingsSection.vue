<script setup lang="ts">
import { storeToRefs } from 'pinia'
import { useMapStore } from '@/stores/map/map.store'
import { ControlVisibility } from '@/types/map.types'
import { CommandName } from '@/lib/command/command-name'
import { SettingsSection, SettingsItem } from '@/components/settings'
import { Switch } from '@/components/ui/switch'
import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import {
  CloudSun,
  CompassIcon,
  LocateIcon,
  Move3dIcon,
  PersonStandingIcon,
  RulerIcon,
  ZoomInIcon,
} from 'lucide-vue-next'

const mapStore = useMapStore()
const { controlSettings } = storeToRefs(mapStore)

type ToggleableControl = 'zoom' | 'locate' | 'weather' | 'camera'

function isControlShown(control: ToggleableControl) {
  return controlSettings.value[control] === ControlVisibility.ALWAYS
}

function setControlShown(control: ToggleableControl, shown: boolean) {
  controlSettings.value[control] = shown
    ? ControlVisibility.ALWAYS
    : ControlVisibility.NEVER
}
</script>

<template>
  <SettingsSection
    id="controls"
    :title="$t('settings.mapSettings.controls.title')"
  >
    <SettingsItem
      :title="$t('settings.mapSettings.controls.zoom')"
      :icon="ZoomInIcon"
    >
      <Switch
        :model-value="isControlShown('zoom')"
        @update:model-value="setControlShown('zoom', $event)"
      />
    </SettingsItem>

    <SettingsItem
      :title="$t('settings.mapSettings.controls.compass')"
      sync-key="app.map.compass"
      :icon="CompassIcon"
    >
      <Select :model-value="controlSettings.compass" @update:model-value="mapStore.chooseCompass($event as typeof controlSettings.compass)">
        <SelectTrigger class="w-fit">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          <SelectGroup>
            <SelectItem :value="ControlVisibility.ALWAYS">
              {{ $t('settings.mapSettings.controls.visibility.always') }}
            </SelectItem>
            <SelectItem :value="ControlVisibility.WHILE_ROTATING">
              {{ $t('settings.mapSettings.controls.visibility.whileRotating') }}
            </SelectItem>
            <SelectItem :value="ControlVisibility.NEVER">
              {{ $t('settings.mapSettings.controls.visibility.never') }}
            </SelectItem>
          </SelectGroup>
        </SelectContent>
      </Select>
    </SettingsItem>

    <SettingsItem
      :title="$t('settings.mapSettings.controls.scale')"
      :icon="RulerIcon"
    >
      <Select v-model="controlSettings.scale">
        <SelectTrigger class="w-fit">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          <SelectGroup>
            <SelectItem :value="ControlVisibility.ALWAYS">
              {{ $t('settings.mapSettings.controls.visibility.always') }}
            </SelectItem>
            <SelectItem :value="ControlVisibility.WHILE_ZOOMING">
              {{ $t('settings.mapSettings.controls.visibility.whileZooming') }}
            </SelectItem>
            <SelectItem :value="ControlVisibility.NEVER">
              {{ $t('settings.mapSettings.controls.visibility.never') }}
            </SelectItem>
          </SelectGroup>
        </SelectContent>
      </Select>
    </SettingsItem>

    <SettingsItem
      :title="$t('settings.mapSettings.controls.streetView')"
      :icon="PersonStandingIcon"
    >
      <Select v-model="controlSettings.streetView">
        <SelectTrigger class="w-fit">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          <SelectGroup>
            <SelectItem :value="ControlVisibility.ALWAYS">
              {{ $t('settings.mapSettings.controls.visibility.always') }}
            </SelectItem>
            <SelectItem :value="ControlVisibility.WHILE_ACTIVE">
              {{ $t('settings.mapSettings.controls.visibility.whileActive') }}
            </SelectItem>
            <SelectItem :value="ControlVisibility.NEVER">
              {{ $t('settings.mapSettings.controls.visibility.never') }}
            </SelectItem>
          </SelectGroup>
        </SelectContent>
      </Select>
    </SettingsItem>

    <SettingsItem
      :title="$t('settings.mapSettings.controls.locate')"
      :icon="LocateIcon"
    >
      <Switch
        :model-value="isControlShown('locate')"
        @update:model-value="setControlShown('locate', $event)"
      />
    </SettingsItem>

    <SettingsItem
      :title="$t('settings.mapSettings.controls.weather')"
      :icon="CloudSun"
    >
      <Switch
        :model-value="isControlShown('weather')"
        @update:model-value="setControlShown('weather', $event)"
      />
    </SettingsItem>

    <SettingsItem
      :title="$t('settings.mapSettings.controls.camera')"
      :description="$t('settings.mapSettings.controls.cameraDescription')"
      :icon="Move3dIcon"
      :command-id="CommandName.TOGGLE_CAMERA_POSITION"
    >
      <Switch
        :model-value="isControlShown('camera')"
        @update:model-value="setControlShown('camera', $event)"
      />
    </SettingsItem>
  </SettingsSection>
</template>
