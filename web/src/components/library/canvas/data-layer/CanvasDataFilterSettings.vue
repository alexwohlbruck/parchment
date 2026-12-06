<script setup lang="ts">
/**
 * Which features a data layer shows: everything, a numeric range, or a
 * checklist of a property's values.
 */
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Input } from '@/components/ui/input'
import { Checkbox } from '@/components/ui/checkbox'
import { Button } from '@/components/ui/button'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import DataSettingRow from './DataSettingRow.vue'
import { categoryFilter, shownValues } from '@/lib/canvas/data-style/data-filter'
import type { PropertyProfile } from '@/lib/canvas/data-style/property-profile'
import { formatClassValue } from '@/lib/canvas/data-style/legend'
import type { CanvasDataFilter } from '@/types/canvas.types'

/** Past this, a checklist is a scroll, not a choice. */
const MAX_LISTED = 50
const EVERYTHING = '__all__'

const props = defineProps<{
  filter: CanvasDataFilter | null | undefined
  profiles: PropertyProfile[]
}>()

const emit = defineEmits<{ update: [filter: CanvasDataFilter | null] }>()

const { t, locale } = useI18n()

const filterable = computed(() =>
  props.profiles.filter(p =>
    p.numeric ? p.max > p.min : p.distinct > 1 && p.distinct <= MAX_LISTED,
  ),
)

const profile = computed(() =>
  props.profiles.find(p => p.name === props.filter?.property),
)

const values = computed(() => profile.value?.values.map(v => v.value) ?? [])
const shown = computed(() => shownValues(props.filter, values.value))

function setProperty(property: string) {
  if (property === EVERYTHING) return emit('update', null)
  const next = props.profiles.find(p => p.name === property)
  if (!next) return
  emit(
    'update',
    next.numeric
      ? { kind: 'range', property, min: null, max: null }
      : { kind: 'category', property, mode: 'exclude', values: [] },
  )
}

function setBound(bound: 'min' | 'max', text: string | number) {
  if (props.filter?.kind !== 'range') return
  const value = String(text).trim() === '' ? null : Number(text)
  if (value !== null && !Number.isFinite(value)) return
  emit('update', { ...props.filter, [bound]: value })
}

function toggle(value: string, visible: boolean) {
  if (!props.filter) return
  const next = new Set(shown.value)
  if (visible) next.add(value)
  else next.delete(value)
  emit('update', categoryFilter(props.filter.property, next, values.value))
}

function showAll() {
  if (!props.filter) return
  emit('update', categoryFilter(props.filter.property, new Set(values.value), values.value))
}
</script>

<template>
  <div>
    <DataSettingRow :label="t('canvases.dataSettings.filter')">
      <Select
        :model-value="filter?.property ?? EVERYTHING"
        @update:model-value="v => setProperty(String(v))"
      >
        <SelectTrigger class="h-7 w-40 text-xs"><SelectValue /></SelectTrigger>
        <SelectContent>
          <SelectItem :value="EVERYTHING" class="text-xs">
            {{ t('canvases.dataSettings.filterAll') }}
          </SelectItem>
          <SelectItem
            v-for="option in filterable"
            :key="option.name"
            :value="option.name"
            class="text-xs"
          >
            {{ option.name }}
          </SelectItem>
        </SelectContent>
      </Select>
    </DataSettingRow>

    <DataSettingRow
      v-if="filter?.kind === 'range' && profile"
      :label="t('canvases.dataSettings.filterRange')"
    >
      <Input
        type="number"
        inputmode="decimal"
        class="h-7 w-[4.75rem] px-2 text-xs tabular-nums"
        :aria-label="t('canvases.dataSettings.filterMin')"
        :placeholder="formatClassValue(profile.min, locale)"
        :model-value="filter.min ?? ''"
        @change="(e: Event) => setBound('min', (e.target as HTMLInputElement).value)"
      />
      <span class="text-xs text-muted-foreground">–</span>
      <Input
        type="number"
        inputmode="decimal"
        class="h-7 w-[4.75rem] px-2 text-xs tabular-nums"
        :aria-label="t('canvases.dataSettings.filterMax')"
        :placeholder="formatClassValue(profile.max, locale)"
        :model-value="filter.max ?? ''"
        @change="(e: Event) => setBound('max', (e.target as HTMLInputElement).value)"
      />
    </DataSettingRow>

    <template v-else-if="filter?.kind === 'category'">
      <ul class="-mx-1 max-h-48 overflow-y-auto pt-0.5">
        <li v-for="item in profile?.values ?? []" :key="item.value">
          <label class="flex items-center gap-2.5 rounded px-1 py-1 text-xs hover:bg-secondary/40 cursor-pointer">
            <Checkbox
              :model-value="shown.has(item.value)"
              @update:model-value="v => toggle(item.value, !!v)"
            />
            <span class="min-w-0 flex-1 truncate">{{ item.value }}</span>
            <span class="tabular-nums text-muted-foreground">{{ item.count }}</span>
          </label>
        </li>
      </ul>
      <Button
        v-if="shown.size < values.length"
        variant="ghost"
        size="sm"
        class="h-7 px-1 text-xs text-muted-foreground"
        @click="showAll"
      >
        {{ t('canvases.dataSettings.showAll') }}
      </Button>
    </template>
  </div>
</template>
