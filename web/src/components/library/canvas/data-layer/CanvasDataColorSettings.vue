<script setup lang="ts">
/**
 * How a data layer is coloured: one colour, a colour per category, or a ramp
 * across a numeric property. Choosing a mode picks the property and classes
 * for you, so the map changes on the first click.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { Feature } from 'geojson'
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { IconPicker } from '@/components/ui/icon-picker'
import DataSettingRow from './DataSettingRow.vue'
import GradientSelect from './GradientSelect.vue'
import {
  categoryColorBy,
  MAX_CLASSES,
  MIN_CLASSES,
  pickCategory,
  pickMeasure,
  valueColorBy,
} from '@/lib/canvas/data-style/data-style-builders'
import {
  COLOR_RAMPS,
  rampGradient,
} from '@/lib/canvas/data-style/color-ramps'
import { classLabels } from '@/lib/canvas/data-style/legend'
import type { PropertyProfile } from '@/lib/canvas/data-style/property-profile'
import {
  CANVAS_CLASS_METHODS,
  type CanvasClassMethod,
  type CanvasColorBy,
  type CanvasDataStyle,
} from '@/types/canvas.types'

type ColorMode = 'simple' | CanvasColorBy['kind']

const props = defineProps<{
  style: CanvasDataStyle
  features: Feature[]
  profiles: PropertyProfile[]
}>()

const emit = defineEmits<{ patch: [patch: Partial<CanvasDataStyle>] }>()

const { t, locale } = useI18n()

const colorBy = computed(() => props.style.colorBy ?? null)
const mode = computed<ColorMode>(() => colorBy.value?.kind ?? 'simple')

const numeric = computed(() =>
  props.profiles.filter(p => p.numeric && p.max > p.min),
)

const modes = computed(() => [
  { id: 'simple' as const, enabled: true },
  { id: 'category' as const, enabled: props.profiles.length > 0 },
  { id: 'value' as const, enabled: numeric.value.length > 0 },
])

const rampOptions = computed(() =>
  COLOR_RAMPS.map(ramp => ({
    id: ramp.id,
    label: t(`canvases.dataSettings.ramps.${ramp.id}`),
    gradient: rampGradient(ramp),
  })),
)

const classOptions = Array.from(
  { length: MAX_CLASSES - MIN_CLASSES + 1 },
  (_, i) => String(MIN_CLASSES + i),
)

function setMode(next: ColorMode) {
  if (next === mode.value) return
  if (next === 'simple') return emit('patch', { colorBy: null })
  const count = props.features.length
  if (next === 'category') {
    const property =
      pickCategory(props.profiles, count)?.name ??
      props.profiles.find(p => !p.numeric)?.name ??
      props.profiles[0].name
    return emit('patch', { colorBy: categoryColorBy(props.features, property) })
  }
  const property = (pickMeasure(props.profiles, count) ?? numeric.value[0]).name
  emit('patch', { colorBy: valueColorBy(props.features, property) })
}

function setProperty(property: string) {
  const current = colorBy.value
  if (!current || property === current.property) return
  emit('patch', {
    colorBy:
      current.kind === 'category'
        ? categoryColorBy(props.features, property)
        : valueColorBy(props.features, property, current),
  })
}

function regrade(options: {
  ramp?: string
  method?: CanvasClassMethod
  classes?: number
}) {
  const current = colorBy.value
  if (current?.kind !== 'value') return
  emit('patch', {
    colorBy: valueColorBy(props.features, current.property, {
      ramp: current.ramp,
      method: current.method,
      classes: current.colors.length,
      ...options,
    }),
  })
}

function setCategoryColor(index: number, color: string) {
  const current = colorBy.value
  if (current?.kind !== 'category') return
  const categories = current.categories.map((c, i) =>
    i === index ? { ...c, color } : c,
  )
  emit('patch', { colorBy: { ...current, categories } })
}

function setOtherColor(color: string) {
  const current = colorBy.value
  if (current?.kind === 'category') {
    emit('patch', { colorBy: { ...current, otherColor: color } })
  }
}

const propertyOptions = computed(() =>
  mode.value === 'value' ? numeric.value : props.profiles,
)

const counts = computed(() => {
  const current = colorBy.value
  if (current?.kind !== 'category') return new Map<string, number>()
  const profile = props.profiles.find(p => p.name === current.property)
  return new Map(profile?.values.map(v => [v.value, v.count]))
})

const valueClasses = computed(() => {
  const current = colorBy.value
  if (current?.kind !== 'value') return []
  const labels = classLabels(current.breaks, locale.value)
  return current.colors.map((color, i) => ({ color, label: labels[i] }))
})
</script>

<template>
  <div class="space-y-1">
    <ToggleGroup
      type="single"
      :model-value="mode"
      class="grid grid-cols-3 gap-1"
      @update:model-value="v => v && setMode(v as ColorMode)"
    >
      <ToggleGroupItem
        v-for="option in modes"
        :key="option.id"
        :value="option.id"
        :disabled="!option.enabled"
        variant="outline"
        class="h-7 w-full px-1 text-xs font-normal text-muted-foreground max-md:h-9 data-[state=on]:text-foreground data-[state=on]:bg-secondary data-[state=on]:ring-1 data-[state=on]:ring-inset data-[state=on]:ring-primary/50"
      >
        {{ t(`canvases.dataSettings.colorModes.${option.id}`) }}
      </ToggleGroupItem>
    </ToggleGroup>

    <DataSettingRow
      v-if="mode === 'simple'"
      :label="t('canvases.dataSettings.color')"
    >
      <IconPicker
        compact
        color-only
        allow-custom-color
        :model-value="{ icon: '', color: style.color ?? 'blue' }"
        @update:model-value="v => emit('patch', { color: v.color })"
      />
    </DataSettingRow>

    <template v-else-if="colorBy">
      <DataSettingRow :label="t('canvases.dataSettings.colorBy')">
        <Select
          :model-value="colorBy.property"
          @update:model-value="v => setProperty(String(v))"
        >
          <SelectTrigger class="h-7 w-40 text-xs"><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="profile in propertyOptions"
              :key="profile.name"
              :value="profile.name"
              class="text-xs"
            >
              {{ profile.name }}
            </SelectItem>
          </SelectContent>
        </Select>
      </DataSettingRow>

      <template v-if="colorBy.kind === 'value'">
        <DataSettingRow :label="t('canvases.dataSettings.ramp')">
          <GradientSelect
            :model-value="colorBy.ramp"
            :options="rampOptions"
            @update:model-value="ramp => regrade({ ramp })"
          />
        </DataSettingRow>
        <DataSettingRow :label="t('canvases.dataSettings.method')">
          <Select
            :model-value="colorBy.method"
            @update:model-value="v => regrade({ method: v as CanvasClassMethod })"
          >
            <SelectTrigger class="h-7 w-40 text-xs"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem
                v-for="method in CANVAS_CLASS_METHODS"
                :key="method"
                :value="method"
                class="text-xs"
              >
                {{ t(`canvases.dataSettings.methods.${method}`) }}
              </SelectItem>
            </SelectContent>
          </Select>
        </DataSettingRow>
        <DataSettingRow :label="t('canvases.dataSettings.classes')">
          <ToggleGroup
            type="single"
            :model-value="String(colorBy.colors.length)"
            class="gap-0.5"
            @update:model-value="v => v && regrade({ classes: Number(v) })"
          >
            <ToggleGroupItem
              v-for="count in classOptions"
              :key="count"
              :value="count"
              variant="ghost"
              class="h-7 w-7 min-w-7 px-0 text-xs font-normal tabular-nums text-muted-foreground max-md:h-9 max-md:w-9 data-[state=on]:bg-secondary data-[state=on]:text-foreground data-[state=on]:ring-1 data-[state=on]:ring-inset data-[state=on]:ring-primary/50"
            >
              {{ count }}
            </ToggleGroupItem>
          </ToggleGroup>
        </DataSettingRow>
        <ul class="pt-1 pb-0.5">
          <li
            v-for="item in valueClasses"
            :key="item.label"
            class="flex items-center gap-2.5 py-0.5 text-xs"
          >
            <span
              class="size-3 shrink-0 rounded-sm"
              :style="{ background: item.color }"
            />
            <span class="tabular-nums text-muted-foreground">{{ item.label }}</span>
          </li>
        </ul>
      </template>

      <ul v-else class="pt-1 -mx-1 max-h-60 overflow-y-auto">
        <li
          v-for="(category, index) in colorBy.categories"
          :key="category.value"
          class="flex items-center gap-2 px-1 py-0.5"
        >
          <IconPicker
            compact
            color-only
            allow-custom-color
            :label="category.value"
            :model-value="{ icon: '', color: category.color }"
            @update:model-value="v => setCategoryColor(index, v.color)"
          />
          <span class="min-w-0 flex-1 truncate text-xs">{{ category.value }}</span>
          <span class="text-xs tabular-nums text-muted-foreground">
            {{ counts.get(category.value) }}
          </span>
        </li>
        <li v-if="colorBy.hasOther" class="flex items-center gap-2 px-1 py-0.5">
          <IconPicker
            compact
            color-only
            allow-custom-color
            :label="t('canvases.dataSettings.other')"
            :model-value="{ icon: '', color: colorBy.otherColor }"
            @update:model-value="v => setOtherColor(v.color)"
          />
          <span class="flex-1 text-xs text-muted-foreground">
            {{ t('canvases.dataSettings.other') }}
          </span>
        </li>
      </ul>
    </template>
  </div>
</template>
