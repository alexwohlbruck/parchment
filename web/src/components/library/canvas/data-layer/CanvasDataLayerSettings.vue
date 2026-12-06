<script setup lang="ts">
/**
 * How a data layer draws.
 *
 * The same features can reasonably be dots, a heatmap of those dots, or the
 * shapes they enclose, so the renderer is a setting rather than something
 * fixed when the file landed. Switching it resets size and opacity to that
 * mode's defaults — a 30px heatmap radius is nonsense as a circle radius —
 * but keeps what the data decides: colours, labels, filters.
 */
import { computed, ref, toRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ResponsiveDialog from '@/components/responsive/ResponsiveDialog.vue'
import { Input } from '@/components/ui/input'
import { Slider } from '@/components/ui/slider'
import { Switch } from '@/components/ui/switch'
import { Button } from '@/components/ui/button'
import { Separator } from '@/components/ui/separator'
import { Spinner } from '@/components/ui/spinner'
import { ITEM_ROW_SURFACES } from '@/components/ui/item-row'
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from '@/components/ui/collapsible'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import DataSettingRow from './DataSettingRow.vue'
import GradientSelect from './GradientSelect.vue'
import CanvasDataColorSettings from './CanvasDataColorSettings.vue'
import CanvasDataFilterSettings from './CanvasDataFilterSettings.vue'
import { useDataLayerFeatures } from '@/composables/canvas/useDataLayerFeatures'
import { DATA_RENDERS, defaultStyleFor } from '@/lib/canvas/data-presets'
import {
  HEATMAP_RAMPS,
  heatmapGradient,
} from '@/lib/canvas/data-style/color-ramps'
import { sizeBy } from '@/lib/canvas/data-style/data-style-builders'
import { profileProperties } from '@/lib/canvas/data-style/property-profile'
import type {
  CanvasDataLayer,
  CanvasDataRender,
  CanvasDataStyle,
} from '@/types/canvas.types'
import {
  ChevronRightIcon,
  CircleDotIcon,
  FlameIcon,
  PentagonIcon,
  SplineIcon,
} from 'lucide-vue-next'

const open = defineModel<boolean>('open', { required: true })

const props = defineProps<{ layer: CanvasDataLayer | null }>()

const emit = defineEmits<{ update: [patch: Partial<CanvasDataLayer>] }>()

const { t } = useI18n()

const RENDER_ICONS: Record<CanvasDataRender, typeof CircleDotIcon> = {
  points: CircleDotIcon,
  lines: SplineIcon,
  shapes: PentagonIcon,
  heatmap: FlameIcon,
}

const MAX_ZOOM = 24
const NONE = '__none__'

const name = ref('')
watch(
  () => [open.value, props.layer?.id] as const,
  () => {
    if (open.value) name.value = props.layer?.name ?? ''
  },
  { immediate: true },
)

const { features, loading } = useDataLayerFeatures(toRef(props, 'layer'))
const profiles = computed(() => profileProperties(features.value))
const numeric = computed(() =>
  profiles.value.filter(p => p.numeric && p.max > p.min),
)

const render = computed(() => props.layer?.render ?? 'points')

const style = computed<CanvasDataStyle>(() => ({
  ...defaultStyleFor(render.value),
  ...props.layer?.style,
}))

/** Bounds that make sense for the knob the current mode uses. */
const sizeRange = computed(() =>
  render.value === 'heatmap'
    ? { min: 5, max: 100, step: 1 }
    : { min: 1, max: 24, step: 0.5 },
)

const heatmapOptions = computed(() =>
  HEATMAP_RAMPS.map(ramp => ({
    id: ramp.id,
    label: t(`canvases.dataSettings.ramps.${ramp.id}`),
    gradient: heatmapGradient(ramp.id),
  })),
)

function setRender(next: CanvasDataRender) {
  if (next === render.value) return
  const kept = props.layer?.style ?? {}
  emit('update', {
    render: next,
    style: {
      ...defaultStyleFor(next),
      colorBy: next === 'heatmap' ? null : kept.colorBy,
      labelProperty: next === 'heatmap' ? null : kept.labelProperty,
      filter: kept.filter,
      minZoom: kept.minZoom,
      maxZoom: kept.maxZoom,
      heatmapRamp: kept.heatmapRamp,
    },
  })
}

function patchStyle(patch: Partial<CanvasDataStyle>) {
  emit('update', { style: { ...props.layer?.style, ...patch } })
}

function setSizeBy(property: string) {
  patchStyle({
    sizeBy: property === NONE ? null : sizeBy(features.value, property),
  })
}

function setSizeRange(range: number[] | undefined) {
  const current = style.value.sizeBy
  if (!current || !range || range.length < 2) return
  patchStyle({ sizeBy: { ...current, range: [range[0], range[1]] } })
}

const zoomRange = computed(() => [
  style.value.minZoom ?? 0,
  style.value.maxZoom ?? MAX_ZOOM,
])

function setZoomRange(range: number[] | undefined) {
  if (!range || range.length < 2) return
  patchStyle({
    minZoom: range[0] > 0 ? range[0] : null,
    maxZoom: range[1] < MAX_ZOOM ? range[1] : null,
  })
}

const zoomLabel = computed(() => {
  const [min, max] = zoomRange.value
  return `${min}–${max}`
})

function commitName() {
  const trimmed = name.value.trim()
  if (trimmed && trimmed !== props.layer?.name) emit('update', { name: trimmed })
}

const featureCount = computed(() => props.layer?.data?.features?.length ?? 0)

const moreOpen = ref(false)
</script>

<template>
  <ResponsiveDialog
    v-model:open="open"
    :title="t('canvases.dataSettings.title')"
    :description="
      layer?.origin?.filename ??
      t('canvases.layers.featureCount', featureCount)
    "
  >
    <template #content>
      <div v-if="layer" class="space-y-3">
        <Input v-model="name" class="h-9" @blur="commitName" @keydown.enter="commitName" />

        <div class="grid grid-cols-4 gap-1">
          <button
            v-for="option in DATA_RENDERS"
            :key="option"
            :class="[
              ITEM_ROW_SURFACES.tile,
              'flex flex-col items-center justify-center gap-1 px-1.5 py-2 transition-colors',
              option === layer.render
                ? 'bg-secondary text-foreground ring-1 ring-inset ring-primary/50'
                : 'text-muted-foreground hover:bg-secondary/40',
            ]"
            :aria-pressed="option === layer.render"
            @click="setRender(option)"
          >
            <component :is="RENDER_ICONS[option]" class="size-4" />
            <span class="text-[11px] leading-tight">
              {{ t(`canvases.layers.renders.${option}`) }}
            </span>
          </button>
        </div>

        <div
          v-if="loading"
          class="flex items-center gap-2 py-1 text-xs text-muted-foreground"
        >
          <Spinner size="icon" />
          {{ t('canvases.dataSettings.loading') }}
        </div>

        <DataSettingRow
          v-if="layer.render === 'heatmap'"
          :label="t('canvases.dataSettings.ramp')"
        >
          <GradientSelect
            :model-value="style.heatmapRamp ?? 'default'"
            :options="heatmapOptions"
            @update:model-value="heatmapRamp => patchStyle({ heatmapRamp })"
          />
        </DataSettingRow>
        <CanvasDataColorSettings
          v-else
          :style="style"
          :features="features"
          :profiles="profiles"
          @patch="patchStyle"
        />

        <Separator />

        <div>
          <DataSettingRow
            v-if="layer.render === 'points' && numeric.length"
            :label="t('canvases.dataSettings.sizeBy')"
          >
            <Select
              :model-value="style.sizeBy?.property ?? NONE"
              @update:model-value="v => setSizeBy(String(v))"
            >
              <SelectTrigger class="h-7 w-40 text-xs"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem :value="NONE" class="text-xs">
                  {{ t('canvases.dataSettings.sameSize') }}
                </SelectItem>
                <SelectItem
                  v-for="profile in numeric"
                  :key="profile.name"
                  :value="profile.name"
                  class="text-xs"
                >
                  {{ profile.name }}
                </SelectItem>
              </SelectContent>
            </Select>
          </DataSettingRow>

          <DataSettingRow
            v-if="layer.render === 'points' && style.sizeBy"
            :label="t('canvases.dataSettings.sizeRange')"
          >
            <Slider
              :model-value="style.sizeBy.range"
              :min="2"
              :max="48"
              :step="1"
              :min-steps-between-thumbs="1"
              class="w-28"
              @update:model-value="setSizeRange"
            />
            <span class="w-12 text-right text-xs tabular-nums text-muted-foreground">
              {{ style.sizeBy.range[0] }}–{{ style.sizeBy.range[1] }}
            </span>
          </DataSettingRow>
          <DataSettingRow
            v-else
            :label="t(`canvases.dataSettings.size.${layer.render}`)"
          >
            <Slider
              :model-value="[style.size ?? 6]"
              :min="sizeRange.min"
              :max="sizeRange.max"
              :step="sizeRange.step"
              class="w-28"
              @update:model-value="v => patchStyle({ size: v?.[0] })"
            />
            <span class="w-12 text-right text-xs tabular-nums text-muted-foreground">
              {{ style.size }}px
            </span>
          </DataSettingRow>

          <DataSettingRow :label="t('canvases.dataSettings.opacity')">
            <Slider
              :model-value="[Math.round((style.opacity ?? 0.9) * 100)]"
              :min="0"
              :max="100"
              :step="5"
              class="w-28"
              @update:model-value="v => patchStyle({ opacity: (v?.[0] ?? 90) / 100 })"
            />
            <span class="w-12 text-right text-xs tabular-nums text-muted-foreground">
              {{ Math.round((style.opacity ?? 0.9) * 100) }}%
            </span>
          </DataSettingRow>

          <DataSettingRow
            v-if="layer.render !== 'heatmap' && profiles.length"
            :label="t('canvases.dataSettings.label')"
          >
            <Select
              :model-value="style.labelProperty ?? NONE"
              @update:model-value="
                v => patchStyle({ labelProperty: v === NONE ? null : String(v) })
              "
            >
              <SelectTrigger class="h-7 w-40 text-xs"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem :value="NONE" class="text-xs">{{ t('general.none') }}</SelectItem>
                <SelectItem
                  v-for="profile in profiles"
                  :key="profile.name"
                  :value="profile.name"
                  class="text-xs"
                >
                  {{ profile.name }}
                </SelectItem>
              </SelectContent>
            </Select>
          </DataSettingRow>

          <CanvasDataFilterSettings
            v-if="profiles.length"
            :filter="style.filter"
            :profiles="profiles"
            @update="filter => patchStyle({ filter })"
          />
        </div>

        <Collapsible v-model:open="moreOpen">
          <CollapsibleTrigger
            class="flex w-full items-center gap-1 py-1 text-xs text-muted-foreground hover:text-foreground"
          >
            <ChevronRightIcon
              class="size-3.5 transition-transform"
              :class="moreOpen && 'rotate-90'"
            />
            {{ t('canvases.dataSettings.more') }}
          </CollapsibleTrigger>
          <CollapsibleContent>
            <DataSettingRow
              v-if="layer.render === 'points'"
              :label="t('canvases.dataSettings.cluster')"
            >
              <Switch
                :model-value="!!style.cluster"
                @update:model-value="v => patchStyle({ cluster: !!v })"
              />
            </DataSettingRow>
            <DataSettingRow :label="t('canvases.dataSettings.zoom')">
              <Slider
                :model-value="zoomRange"
                :min="0"
                :max="MAX_ZOOM"
                :step="1"
                :min-steps-between-thumbs="1"
                class="w-28"
                @update:model-value="setZoomRange"
              />
              <span class="w-12 text-right text-xs tabular-nums text-muted-foreground">
                {{ zoomLabel }}
              </span>
            </DataSettingRow>
          </CollapsibleContent>
        </Collapsible>

        <Button variant="outline" class="w-full" @click="open = false">
          {{ t('general.done') }}
        </Button>
      </div>
    </template>
  </ResponsiveDialog>
</template>
