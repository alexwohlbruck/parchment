<script setup lang="ts">
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { watchThrottled } from '@vueuse/core'
import { MoonIcon, SunIcon, Trash2Icon } from 'lucide-vue-next'
import DetailPanelLayout from '@/components/sheet/layouts/DetailPanelLayout.vue'
import SheetFooter from '@/components/sheet/SheetFooter.vue'
import ColorRow from '@/components/map-style/ColorRow.vue'
import DescribeStyleField from '@/components/map-style/DescribeStyleField.vue'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Switch } from '@/components/ui/switch'
import { SectionHeader } from '@/components/ui/section-header'
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { useMapStylesStore, DRAFT_STYLE_ID } from '@/stores/map-style/map-styles.store'
import { useMapStore } from '@/stores/map/map.store'
import { useThemeStore } from '@/stores/theme.store'
import { useMapStyleService } from '@/services/map-style/map-style.service'
import { useAppService } from '@/services/app.service'
import { illegibleLabels, paletteFromStyle, withLegibleLabels } from '@/lib/map-style/style-palette'
import type { FlavorId } from '@/lib/map-style/tokens'
import { toast } from '@/lib/toast'
import { AppRoute } from '@/router/app-route'
import { customMapStyleId } from '@/types/map.types'
import {
  MAP_STYLE_COLOR_GROUPS,
  MAP_STYLE_FONTS,
  type MapStyleColorGroup,
  type MapStyleFont,
  type MapStylePalette,
} from '@/types/map-style.types'

/** Editing a saved style when set; making a new one otherwise. */
const props = defineProps<{ id?: string }>()

const { t } = useI18n()
const router = useRouter()
const store = useMapStylesStore()
const mapStore = useMapStore()
const themeStore = useThemeStore()
const service = useMapStyleService()
const appService = useAppService()

const editing = props.id ? store.styles.find(s => s.id === props.id) : undefined
if (props.id && !editing) router.replace({ name: AppRoute.APPEARANCE })

const name = ref(editing?.name ?? '')
const palette = shallowRef<MapStylePalette>(editing?.palette ?? paletteFromStyle(mapStore.settings.mapStyle))
const appFlavor = computed<FlavorId>(() => (themeStore.isDark ? 'dark' : 'light'))
const flavor = ref<FlavorId>(appFlavor.value)
const saving = ref(false)

const styleId = editing ? customMapStyleId(editing.id) : DRAFT_STYLE_ID
const showDraft = () => {
  store.draft = { id: styleId, palette: palette.value, flavor: flavor.value === appFlavor.value ? null : flavor.value }
}
showDraft()
watchThrottled(palette, showDraft, { throttle: 150, trailing: true })
watch([flavor, appFlavor], showDraft)
onBeforeUnmount(() => (store.draft = null))

const colors = computed(() => palette.value[flavor.value])
const unreadable = computed(() => illegibleLabels(colors.value))

const GROUPS = Object.keys(MAP_STYLE_COLOR_GROUPS) as MapStyleColorGroup[]

function setColor(group: MapStyleColorGroup, key: string, color: string) {
  const current = palette.value[flavor.value]
  palette.value = { ...palette.value, [flavor.value]: { ...current, [group]: { ...current[group], [key]: color } } }
}

function fixLabels() {
  palette.value = { ...palette.value, [flavor.value]: withLegibleLabels(colors.value) }
}

function designed(style: { name: string; palette: MapStylePalette }) {
  palette.value = style.palette
  if (!name.value.trim()) name.value = style.name
}

const leave = () => (window.history.state?.back ? router.back() : router.replace({ name: AppRoute.APPEARANCE }))

async function save() {
  saving.value = true
  const input = { name: name.value.trim() || t('mapStyles.namePlaceholder'), palette: palette.value }
  try {
    if (editing) {
      await service.updateStyle(editing.id, input)
    } else {
      const created = await service.createStyle(input)
      mapStore.setMapStyle(customMapStyleId(created.id))
    }
    leave()
  } catch (error: any) {
    toast.error(error?.response?.data?.message ?? t('mapStyles.saveFailed'), { cause: error })
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (!editing) return
  const confirmed = await appService.confirm({
    title: t('mapStyles.delete.title', { name: editing.name }),
    description: t('mapStyles.delete.description'),
    destructive: true,
    continueText: t('mapStyles.delete.action'),
  })
  if (!confirmed) return
  try {
    await service.deleteStyle(editing.id)
    leave()
  } catch (error: any) {
    toast.error(error?.response?.data?.message ?? t('mapStyles.delete.failed'), { cause: error })
  }
}
</script>

<template>
  <DetailPanelLayout :title="editing ? editing.name : t('mapStyles.newTitle')">
    <template v-if="editing" #actions>
      <Button variant="ghost" size="icon" :aria-label="t('mapStyles.delete.action')" @click="remove">
        <Trash2Icon class="size-4" />
      </Button>
    </template>

    <div class="flex flex-col gap-3">
      <DescribeStyleField @designed="designed" />
      <Input v-model="name" :placeholder="t('mapStyles.namePlaceholder')" maxlength="60" />
    </div>

    <ToggleGroup
      :model-value="flavor"
      type="single"
      variant="outline"
      class="mt-4 w-full"
      @update:model-value="value => value && (flavor = value as FlavorId)"
    >
      <ToggleGroupItem value="light" class="flex-1 gap-1.5">
        <SunIcon class="size-4" />
        {{ t('mapStyles.day') }}
      </ToggleGroupItem>
      <ToggleGroupItem value="dark" class="flex-1 gap-1.5">
        <MoonIcon class="size-4" />
        {{ t('mapStyles.night') }}
      </ToggleGroupItem>
    </ToggleGroup>

    <div v-if="unreadable.length" class="mt-3 flex items-center gap-3 rounded-lg bg-muted px-3 py-2 text-sm">
      <span class="flex-1">{{ t('mapStyles.illegible') }}</span>
      <Button size="sm" variant="secondary" @click="fixLabels">{{ t('mapStyles.fix') }}</Button>
    </div>

    <template v-for="group in GROUPS" :key="group">
      <SectionHeader :title="t(`mapStyles.groups.${group}`)" class="mt-5 mb-1 px-1" />
      <ColorRow
        v-for="key in MAP_STYLE_COLOR_GROUPS[group]"
        :key="key"
        :label="t(`mapStyles.colors.${group}.${key}`)"
        :color="(colors[group] as Record<string, string>)[key]"
        @change="setColor(group, key, $event)"
      />
    </template>

    <SectionHeader :title="t('mapStyles.groups.type')" class="mt-5 mb-1 px-1" />
    <div class="flex items-center gap-3 px-1 py-1.5">
      <span class="flex-1 text-sm">{{ t('mapStyles.font') }}</span>
      <Select
        :model-value="palette.font"
        @update:model-value="value => (palette = { ...palette, font: value as MapStyleFont })"
      >
        <SelectTrigger class="w-fit">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          <SelectItem v-for="font in MAP_STYLE_FONTS" :key="font" :value="font">{{ font }}</SelectItem>
        </SelectContent>
      </Select>
    </div>
    <label class="flex cursor-pointer items-center gap-3 px-1 py-1.5">
      <span class="flex-1 text-sm">{{ t('mapStyles.uppercaseRoadLabels') }}</span>
      <Switch
        :model-value="palette.uppercaseRoadLabels"
        @update:model-value="value => (palette = { ...palette, uppercaseRoadLabels: value })"
      />
    </label>

    <SheetFooter
      class="flex flex-col gap-2 px-4 pt-2 pb-3 md:-mx-4 md:-mb-4 bg-background/80 backdrop-blur-xl border-t border-border/50"
    >
      <Button :disabled="saving" @click="save">
        {{ editing ? t('mapStyles.save') : t('mapStyles.create') }}
      </Button>
    </SheetFooter>
  </DetailPanelLayout>
</template>
