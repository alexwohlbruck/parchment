<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { Span } from '@/components/ui/typography'
import { Slider } from '@/components/ui/slider'
import { Button } from '@/components/ui/button'
import { Switch } from '@/components/ui/switch'
import {
  CheckIcon,
  MountainSnowIcon,
  Building2Icon,
  TreePineIcon,
  SproutIcon,
  MapIcon,
  MilestoneIcon,
  InfoIcon,
  TrainIcon,
  MapPinIcon,
  RouteIcon,
  DoorOpenIcon,
  SunIcon,
  PaletteIcon,
  PlusIcon,
} from 'lucide-vue-next'
import {
  useThemeStore,
  allColors,
  colorSchemes,
  uiScales,
  uiThemes,
  type ColorScheme,
  type UiTheme,
} from '@/stores/theme.store'
import { useMapStore } from '@/stores/map.store'
import { useMapStylesStore } from '@/stores/map-styles.store'
import { AppRoute } from '@/router'
import { usePowerStore } from '@/stores/power.store'
import { useMapService } from '@/services/map/map.service'
import {
  MapEngine,
  ShadowMode,
  type MapStyleId,
  type PoiStyleId,
} from '@/types/map.types'
import { palette } from '@/lib/palette'
import type { PaletteColor } from '@/lib/palette'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { SettingsSection, SettingsItem } from '@/components/settings'
import { CommandName } from '@/stores/command.store'
import Layers from '@/components/library/layers/LayerList.vue'
import ControlSettingsSection from '@/components/map/controls/ControlSettingsSection.vue'
import ImageryStackSettings from '@/components/map/imagery/ImageryStackSettings.vue'

// Theme store
const themeStore = useThemeStore()
const { colorScheme, accentColor, radius, uiScale, uiTheme } = storeToRefs(themeStore)
const { setColorScheme, setAccentColor, setRadius, setUiScale, setUiTheme } = themeStore

// Map store
const mapStore = useMapStore()
const mapStylesStore = useMapStylesStore()
const power = usePowerStore()
const mapService = useMapService()
const { settings } = storeToRefs(mapStore)

const isMaplibre = computed(() => settings.value.engine === MapEngine.MAPLIBRE)

// Convert radius to slider format (array)
const sliderRadius = ref([radius.value])

// Keep sliderRadius in sync with radius from store
watch(radius, newValue => {
  sliderRadius.value = [newValue]
})

// Function to update radius when slider changes
const updateRadius = (value: number[] | undefined) => {
  if (value && value.length > 0) {
    setRadius(value[0])
  }
}

// Function to handle theme color selection
const handleColorChange = (value: any) => {
  setAccentColor(value as (typeof allColors)[number])
}
</script>

<template>
  <div class="flex flex-col gap-4">
    <SettingsSection
      id="app-theme"
      :title="$t('settings.appearance.appTheme.title')"
    >
      <SettingsItem :title="$t('settings.appearance.appTheme.uiTheme.title')" sync-key="app.theme.uiTheme">
        <Select
          :model-value="uiTheme"
          @update:model-value="value => setUiTheme(value as UiTheme)"
        >
          <SelectTrigger class="w-fit">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="theme in uiThemes"
              :key="theme"
              :value="theme"
            >
              {{ $t(`settings.appearance.appTheme.uiTheme.values.${theme}`) }}
            </SelectItem>
          </SelectContent>
        </Select>
      </SettingsItem>

      <SettingsItem :title="$t('settings.appearance.appTheme.color.title')" sync-key="app.theme.accentColor">
        <Select
          :model-value="accentColor"
          @update:model-value="handleColorChange"
        >
          <SelectTrigger class="w-fit">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectGroup>
              <SelectItem
                v-for="color in allColors"
                :key="color"
                :value="color"
              >
                <div class="flex items-center gap-2">
                  <div
                    class="w-2.5 h-2.5 rounded-full"
                    :style="{ backgroundColor: palette[color as PaletteColor]?.[500] }"
                  ></div>
                  <Span>{{
                    $t(`settings.appearance.appTheme.color.values.${color}`)
                  }}</Span>
                </div>
              </SelectItem>
            </SelectGroup>
          </SelectContent>
        </Select>
      </SettingsItem>

      <SettingsItem :title="$t('settings.appearance.appTheme.radius.title')" sync-key="app.theme.radius">
        <div class="flex min-w-0 items-center gap-2">
          <Span class="text-sm text-muted-foreground font-medium">
            {{ sliderRadius[0] }}
          </Span>
          <Slider
            v-model="sliderRadius"
            class="w-48 min-w-0"
            :default-value="[0.5]"
            :max="1"
            :step="0.25"
            @update:model-value="updateRadius"
          />
        </div>
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.appearance.appTheme.theme.title')"
        sync-key="app.theme.colorScheme"
        :command-id="CommandName.TOGGLE_THEME"
      >
        <Select
          :model-value="colorScheme"
          @update:model-value="value => setColorScheme(value as ColorScheme)"
        >
          <SelectTrigger class="w-fit">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="scheme in colorSchemes"
              :key="scheme"
              :value="scheme"
            >
              {{ $t(`settings.appearance.appTheme.theme.values.${scheme}`) }}
            </SelectItem>
          </SelectContent>
        </Select>
      </SettingsItem>

      <SettingsItem :title="$t('settings.appearance.appTheme.uiScale.title')">
        <Select
          :model-value="String(uiScale)"
          @update:model-value="value => setUiScale(Number(value))"
        >
          <SelectTrigger class="w-fit">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="scale in uiScales"
              :key="scale"
              :value="String(scale)"
            >
              {{ `${Math.round(scale * 100)}%` }}
            </SelectItem>
          </SelectContent>
        </Select>
      </SettingsItem>
    </SettingsSection>

    <!-- Map configuration -->
    <SettingsSection
      id="configuration"
      :title="$t('settings.mapSettings.configuration.title')"
      :description="power.saving ? $t('settings.mapSettings.configuration.batterySaverNote') : undefined"
    >
      <SettingsItem
        :title="$t('settings.mapSettings.configuration.3dBuildings')"
        :icon="Building2Icon"
      >
        <Switch
          :model-value="settings.buildings3d"
          @update:model-value="mapService.toggle3dBuildings()"
        />
      </SettingsItem>

      <SettingsItem
        v-if="settings.engine === MapEngine.MAPLIBRE"
        :title="$t('settings.mapSettings.configuration.3dObjects')"
        :icon="TreePineIcon"
      >
        <Switch
          :model-value="settings.objects3d"
          @update:model-value="mapService.toggle3dObjects()"
        />
      </SettingsItem>

      <SettingsItem
        v-if="isMaplibre"
        :title="$t('settings.mapSettings.configuration.season.toggle')"
        :icon="SproutIcon"
      >
        <Switch
          :model-value="settings.seasons ?? true"
          @update:model-value="v => (settings.seasons = v)"
        />
      </SettingsItem>

      <SettingsItem
        v-if="isMaplibre"
        :title="$t('settings.mapSettings.configuration.shadows.title')"
        :icon="SunIcon"
      >
        <Select
          :model-value="settings.shadows"
          @update:model-value="v => (settings.shadows = v as ShadowMode)"
        >
          <SelectTrigger class="w-fit">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="mode in Object.values(ShadowMode)"
              :key="mode"
              :value="mode"
            >
              {{ $t(`settings.mapSettings.configuration.shadows.values.${mode}`) }}
            </SelectItem>
          </SelectContent>
        </Select>
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.mapSettings.configuration.3dTerrain')"
        :icon="MountainSnowIcon"
        :badge="$t('settings.mapSettings.configuration.experimental')"
      >
        <Switch
          :model-value="settings.terrain3d"
          @update:model-value="mapService.toggle3dTerrain()"
        />
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.mapSettings.configuration.hdRoads')"
        :icon="RouteIcon"
        :badge="$t('settings.mapSettings.configuration.experimental')"
      >
        <Switch
          :model-value="mapStore.hdRoads"
          @update:model-value="mapService.toggleHdRoads()"
        />
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.mapSettings.configuration.indoorMaps')"
        sync-key="app.map.indoorMaps"
        :description="
          $t('settings.mapSettings.configuration.indoorMapsDescription')
        "
        :icon="DoorOpenIcon"
      >
        <Switch
          :model-value="settings.indoorMaps"
          @update:model-value="mapService.toggleIndoorMaps()"
        />
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.mapSettings.configuration.poiLabels')"
        sync-key="app.map.poiLabels"
        :icon="InfoIcon"
      >
        <Switch
          :model-value="settings.poiLabels"
          @update:model-value="mapService.togglePoiLabels()"
        />
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.mapSettings.configuration.roadLabels')"
        sync-key="app.map.roadLabels"
        :icon="MilestoneIcon"
      >
        <Switch
          :model-value="settings.roadLabels"
          @update:model-value="mapService.toggleRoadLabels()"
        />
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.mapSettings.configuration.transitLabels')"
        sync-key="app.map.transitLabels"
        :icon="TrainIcon"
      >
        <Switch
          :model-value="settings.transitLabels"
          @update:model-value="mapService.toggleTransitLabels()"
        />
      </SettingsItem>

      <SettingsItem
        :title="$t('settings.mapSettings.configuration.placeLabels')"
        sync-key="app.map.placeLabels"
        :icon="MapPinIcon"
      >
        <Switch
          :model-value="settings.placeLabels"
          @update:model-value="mapService.togglePlaceLabels()"
        />
      </SettingsItem>
    </SettingsSection>

    <ControlSettingsSection />

    <SettingsSection
      id="style"
      :title="$t('settings.mapSettings.style.title')"
    >
      <SettingsItem
        :title="$t('settings.mapSettings.style.mapStyle')"
        sync-key="app.map.mapStyle"
        :description="
          isMaplibre
            ? $t('settings.mapSettings.style.descriptionMaplibre')
            : $t('settings.mapSettings.style.descriptionMapbox')
        "
        :icon="MapIcon"
      >
        <Select
          :model-value="
            isMaplibre ? settings.mapStyle : 'mapbox-standard'
          "
          :disabled="!isMaplibre"
          @update:model-value="
            v => mapStore.setMapStyle(v as MapStyleId)
          "
        >
          <SelectTrigger class="w-fit">
            <SelectValue :placeholder="$t('settings.mapSettings.style.placeholder')" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem v-if="!isMaplibre" value="mapbox-standard">
              Mapbox Standard
            </SelectItem>
            <SelectItem v-for="style in mapStylesStore.options" :key="style.id" :value="style.id">
              {{ style.name }}
            </SelectItem>
          </SelectContent>
        </Select>
      </SettingsItem>

      <SettingsItem
        v-if="isMaplibre"
        :title="$t('settings.mapSettings.style.custom')"
        :description="$t('settings.mapSettings.style.customDescription')"
        :icon="PaletteIcon"
      >
        <Button variant="outline" size="sm" class="gap-1.5" as-child>
          <RouterLink :to="{ name: AppRoute.MAP_STYLE_NEW }">
            <PlusIcon class="size-4" />
            {{ $t('settings.mapSettings.style.newStyle') }}
          </RouterLink>
        </Button>
      </SettingsItem>

      <template v-if="isMaplibre">
        <SettingsItem v-for="style in mapStylesStore.styles" :key="style.id" :title="style.name" class="pl-8">
          <Button variant="ghost" size="sm" as-child>
            <RouterLink :to="{ name: AppRoute.MAP_STYLE_EDITOR, params: { id: style.id } }">
              {{ $t('settings.mapSettings.style.edit') }}
            </RouterLink>
          </Button>
        </SettingsItem>
      </template>

      <SettingsItem
        v-if="isMaplibre"
        :title="$t('settings.mapSettings.style.poiStyle')"
        sync-key="app.map.poiStyle"
        :icon="MapPinIcon"
      >
        <Select
          :model-value="settings.poiStyle"
          @update:model-value="v => mapStore.setPoiStyle(v as PoiStyleId)"
        >
          <SelectTrigger class="w-fit">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="badge">
              {{ $t('settings.mapSettings.style.poiStyleBadge') }}
            </SelectItem>
            <SelectItem value="glyph">
              {{ $t('settings.mapSettings.style.poiStyleGlyph') }}
            </SelectItem>
          </SelectContent>
        </Select>
      </SettingsItem>

      <ImageryStackSettings v-if="isMaplibre" />
    </SettingsSection>

    <!-- Layers configuration -->
    <Layers />
  </div>
</template>
