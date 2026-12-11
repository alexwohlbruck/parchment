<script setup lang="ts">
import {
  ArrowUpDownIcon,
  SlidersHorizontalIcon,
  XIcon,
  MapIcon,
  LocateFixedIcon,
} from 'lucide-vue-next'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import type { MenuItemDefinition } from '@/components/responsive/menu.types'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import HoursFilter from '@/components/search/HoursFilter.vue'
import {
  HOURS_FILTER_ID,
  type FilterDef,
  type FilterValue,
  type SearchContext,
  type SortDef,
} from '@/lib/search/search-filters'
import type { ChipOption } from '@/components/ui/chip'
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'

const props = defineProps<{
  filterDefs: FilterDef[]
  filterValues: Record<string, FilterValue>
  filterOptions: Record<string, ChipOption[]>
  sortOptions: SortDef[]
  sortBy: string
  searchContext: SearchContext
  hasGeolocation: boolean
  previewHours: (value: string) => { matches: number; unlisted: number }
}>()

const emit = defineEmits<{
  'update:filter': [id: string, value: FilterValue]
  'update:sortBy': [value: string]
  'update:searchContext': [value: SearchContext]
}>()

interface FilterChip {
  id: string
  label: string
  value: FilterValue
  def: FilterDef
}

const { t } = useI18n()

const sortOpen = ref(false)
const filterOpen = ref(false)

const sortMenuItems = computed<MenuItemDefinition[]>(() =>
  props.sortOptions.map(s => ({
    type: 'item' as const,
    id: s.id,
    label: s.label,
    active: props.sortBy === s.id,
    onSelect: () => emit('update:sortBy', s.id),
  })),
)

const sortLabel = computed(() => {
  const selected = props.sortOptions.find(s => s.id === props.sortBy)
  return selected?.label ?? t('search.sort.title')
})

const menuFilterDefs = computed(() => props.filterDefs.filter(def => def.type !== 'custom'))
const hasHoursFilter = computed(() => props.filterDefs.some(def => def.id === HOURS_FILTER_ID))
const hoursValue = computed(() => {
  const value = props.filterValues[HOURS_FILTER_ID]
  return typeof value === 'string' ? value : null
})

const activeFilterCount = computed(() =>
  menuFilterDefs.value.filter(def => {
    const value = props.filterValues[def.id] ?? def.defaultValue
    if (value === null || value === undefined) return false
    if (value === def.defaultValue) return false
    if (Array.isArray(value) && value.length === 0) return false
    return true
  }).length,
)

const filterMenuItems = computed<MenuItemDefinition[]>(() =>
  menuFilterDefs.value.map(def => {
    if (def.type === 'toggle') {
      return {
        type: 'item' as const,
        id: def.id,
        label: def.label,
        active: !!getFilterValue(def),
        keepOpen: true,
        onSelect: () => emit('update:filter', def.id, !getFilterValue(def)),
      }
    }

    const options = getFilterOptions(def)
    return {
      type: 'submenu' as const,
      id: def.id,
      label: def.label,
      active: isFilterActive(def),
      searchable: options.length > 15,
      items: options.map(opt => ({
        type: 'item' as const,
        id: `${def.id}:${opt.value}`,
        label: opt.label,
        active: isOptionSelected(def, opt.value),
        keepOpen: true,
        onSelect: () => handleDropdownSelect(def, opt.value),
      })),
    }
  }),
)

const activeFilterChips = computed(() => {
  const chips: FilterChip[] = []
  for (const def of menuFilterDefs.value) {
    const value = props.filterValues[def.id] ?? def.defaultValue
    if (value === null || value === undefined) continue
    if (value === def.defaultValue) continue
    if (Array.isArray(value) && value.length === 0) continue

    if (def.type === 'toggle') {
      chips.push({ id: def.id, label: def.label, value: true, def })
    } else if (def.type === 'multi-select' && Array.isArray(value)) {
      const options = getFilterOptions(def)
      for (const v of value) {
        const opt = options.find(o => o.value === v)
        chips.push({
          id: def.id,
          label: `${def.label}: ${opt?.label ?? v}`,
          value: v,
          def,
        })
      }
    } else {
      const options = getFilterOptions(def)
      const opt = options.find(o => String(o.value) === String(value))
      chips.push({
        id: def.id,
        label: `${def.label}: ${opt?.label ?? value}`,
        value,
        def,
      })
    }
  }
  return chips
})

function getFilterValue(def: FilterDef): FilterValue {
  return props.filterValues[def.id] ?? def.defaultValue
}

function getFilterOptions(def: FilterDef): ChipOption[] {
  return props.filterOptions[def.id] ?? def.getOptions?.([]) ?? []
}

function handleDropdownSelect(def: FilterDef, value: ChipOption['value']) {
  if (def.type === 'multi-select') {
    const selected = getFilterValue(def)
    const current = Array.isArray(selected) ? [...selected] : []
    const idx = current.indexOf(String(value))
    if (idx >= 0) {
      current.splice(idx, 1)
    } else {
      current.push(String(value))
    }
    emit('update:filter', def.id, current)
  } else {
    const currentValue = getFilterValue(def)
    emit('update:filter', def.id, currentValue === value ? null : value)
  }
}

function removeFilterChip(chip: FilterChip) {
  if (chip.def.type === 'toggle') {
    emit('update:filter', chip.id, false)
  } else if (chip.def.type === 'multi-select') {
    const selected = getFilterValue(chip.def)
    const current = Array.isArray(selected) ? selected : []
    emit('update:filter', chip.id, current.filter(v => v !== chip.value))
  } else {
    emit('update:filter', chip.id, null)
  }
}

function clearAllFilters() {
  for (const def of props.filterDefs) {
    emit('update:filter', def.id, def.defaultValue)
  }
}

function isFilterActive(def: FilterDef): boolean {
  const value = getFilterValue(def)
  if (value === null || value === undefined) return false
  if (value === def.defaultValue) return false
  if (Array.isArray(value) && value.length === 0) return false
  return true
}

function isOptionSelected(def: FilterDef, optionValue: ChipOption['value']): boolean {
  const value = getFilterValue(def)
  if (def.type === 'multi-select') {
    return Array.isArray(value) && value.includes(String(optionValue))
  }
  return String(value) === String(optionValue)
}
</script>

<template>
  <div class="flex flex-col gap-1.5">
    <!-- Row 1: Sort + Filters -->
    <div class="flex flex-row flex-wrap gap-1.5 items-center overflow-visible">
      <!-- Sort -->
      <ResponsiveDropdown
        :items="sortMenuItems"
        :open="sortOpen"
        :title="t('search.sort.title')"
        content-class="w-40"
        @update:open="sortOpen = $event"
      >
        <template #trigger="{ open }">
          <Button
            variant="outline"
            size="xs"
            class="rounded-full gap-1 bg-background"
            @click="open"
          >
            <ArrowUpDownIcon class="size-3.5" />
            <span>{{ sortLabel }}</span>
          </Button>
        </template>
      </ResponsiveDropdown>

      <!-- Search context toggle -->
      <Button
        v-if="hasGeolocation"
        variant="outline"
        size="xs"
        class="rounded-full gap-1 bg-background"
        @click="emit('update:searchContext', searchContext === 'nearby' ? 'map' : 'nearby')"
      >
        <LocateFixedIcon v-if="searchContext === 'nearby'" class="size-3.5" />
        <MapIcon v-else class="size-3.5" />
        <span>{{ t(searchContext === 'nearby' ? 'search.context.nearMe' : 'search.context.thisArea') }}</span>
      </Button>

      <HoursFilter
        v-if="hasHoursFilter"
        :model-value="hoursValue"
        :preview="previewHours"
        @update:model-value="emit('update:filter', HOURS_FILTER_ID, $event)"
      />

      <!-- Filters -->
      <ResponsiveDropdown
        v-if="menuFilterDefs.length > 0"
        :items="filterMenuItems"
        :open="filterOpen"
        :title="t('search.filters.title')"
        content-class="w-48"
        @update:open="filterOpen = $event"
      >
        <template #trigger="{ open }">
          <Button
            variant="outline"
            size="xs"
            class="rounded-full gap-1 bg-background relative overflow-visible"
            @click="open"
          >
            <SlidersHorizontalIcon class="size-3.5" />
            <span>{{ t('search.filters.title') }}</span>
            <Badge
              v-if="activeFilterCount > 0"
              variant="primary"
              class="absolute -top-1.5 -right-1.5 px-1 py-0 text-[10px] min-w-4 h-4 justify-center"
            >
              {{ activeFilterCount }}
            </Badge>
          </Button>
        </template>
      </ResponsiveDropdown>
    </div>

    <!-- Row 2: Active filter chips (removable) -->
    <div
      v-if="activeFilterChips.length > 0"
      class="flex items-center gap-1.5 flex-wrap"
    >
      <button
        v-for="chip in activeFilterChips"
        :key="`${chip.id}:${chip.value}`"
        class="inline-flex items-center gap-1 rounded-full border bg-background text-foreground px-2.5 py-0.5 text-xs font-medium hover:bg-muted transition-colors cursor-pointer"
        @click="removeFilterChip(chip)"
      >
        {{ chip.label }}
        <XIcon class="size-3" />
      </button>
      <button
        class="text-xs text-muted-foreground hover:text-foreground transition-colors px-1 cursor-pointer"
        @click="clearAllFilters"
      >
        {{ t('search.filters.clearAll') }}
      </button>
    </div>
  </div>
</template>
