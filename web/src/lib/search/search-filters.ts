import type { Component } from 'vue'
import type { Place } from '@/types/place.types'
import type { FilterOption } from '@/types/search.types'
import type { Translate } from '@/lib/i18n/translate.types'
import { matchesHoursFilter, parseHoursFilter } from '@/lib/search/hours-filter'
import { getOsmTagLabel } from '@/lib/place/osm-tag-labels'
import * as turf from '@turf/turf'
import { isFilterableField } from '@server/lib/search/tag-filters'
import {
  ClockIcon,
  LockIcon,
  DollarSignIcon,
  TagIcon,
} from 'lucide-vue-next'

/** A `custom` filter has its own control instead of a row in the filters menu. */
export type FilterType = 'toggle' | 'select' | 'multi-select' | 'custom'

export type FilterValue = string | number | boolean | string[] | null

export type SearchContext = 'map' | 'nearby'

export interface FilterDef {
  id: string
  type: FilterType
  label: string
  icon: Component
  defaultValue: FilterValue
  isAvailable: (places: Place[]) => boolean
  getOptions?: (places: Place[]) => FilterOption[]
  // Method syntax so each definition can narrow `value` to the shape its type stores.
  match(place: Place, value: FilterValue): boolean
  toServerFilter?(value: FilterValue): Record<string, string | string[] | boolean> | null
}

export interface SortContext {
  mapCenter: [number, number]
  userLocation: [number, number] | null
}

export interface SortDef {
  id: string
  label: string
  isAvailable: (places: Place[], ctx?: SortContext) => boolean
  compare: (a: Place, b: Place, ctx: SortContext) => number
  serverValue?: string
}

export interface FieldDefinition {
  id: string
  key: string
  type: string
  label: string
  placeholder?: string
  options?: Record<string, string | { title: string }>
}

function placeCenter(place: Place): [number, number] {
  const c = place.geometry?.value?.center
  return c ? [c.lng, c.lat] : [0, 0]
}

function formatTagLabel(value: string): string {
  return value.replace(/_/g, ' ').replace(/\b\w/g, l => l.toUpperCase())
}

function getOptionLabel(opt: string | { title: string }): string {
  if (typeof opt === 'string') return opt
  return opt.title
}

export const HOURS_FILTER_ID = 'hours'

const ACCESS_VALUES = ['private', 'permissive', 'customers', 'permit', 'destination'] as const

export const filterDefinitions = (t: Translate): FilterDef[] => [
  {
    id: HOURS_FILTER_ID,
    type: 'custom',
    label: t('search.hours.label'),
    icon: ClockIcon,
    defaultValue: null,
    isAvailable: () => true,
    match: (place, value: string | null) => {
      const filter = parseHoursFilter(value)
      if (!filter) return true
      return matchesHoursFilter(place.openingHours?.value, filter, place.timezone) !== false
    },
    toServerFilter: (value: string | null) =>
      parseHoursFilter(value) ? { hasHours: true } : null,
  },
  {
    id: 'access',
    type: 'multi-select',
    label: t('place.osmTags.labels.access'),
    icon: LockIcon,
    defaultValue: [],
    isAvailable: () => true,
    getOptions: () => [
      { label: t('search.filters.access.public'), value: 'yes' },
      ...ACCESS_VALUES.map(value => ({ label: t(`search.filters.access.${value}`), value })),
    ],
    match: (place, selected: string[]) => {
      if (!selected.length) return true
      return selected.includes(place.tags?.access ?? '')
    },
    toServerFilter: (selected: string[]) =>
      selected.length ? { access: selected } : null,
  },
  {
    id: 'fee',
    type: 'select',
    label: t('place.osmTags.labels.fee'),
    icon: DollarSignIcon,
    defaultValue: null,
    isAvailable: () => true,
    getOptions: () => [
      { label: t('search.filters.fee.free'), value: 'free' },
      { label: t('search.filters.fee.paid'), value: 'paid' },
    ],
    match: (place, value: string | null) => {
      if (!value) return true
      if (value === 'free') return place.tags?.fee === 'no'
      if (value === 'paid') return place.tags?.fee === 'yes'
      return true
    },
    toServerFilter: (value: string | null) =>
      value ? { fee: value === 'free' ? 'no' : 'yes' } : null,
  },
]

// Tag keys already handled by hardcoded definitions above
const HARDCODED_TAG_KEYS = new Set(['access', 'fee'])

export function generateFiltersFromFields(fields: FieldDefinition[]): FilterDef[] {
  const seen = new Set<string>()
  return fields
    .filter(field => {
      if (!isFilterableField(field)) return false
      if (HARDCODED_TAG_KEYS.has(field.key)) return false
      if (seen.has(field.key)) return false
      seen.add(field.key)
      return true
    })
    .map(field => {
      if (field.type === 'check') return createCheckFilter(field)
      if (field.type === 'semiCombo') return createSemiComboFilter(field)
      return createComboFilter(field)
    })
}

function createCheckFilter(field: FieldDefinition): FilterDef {
  return {
    id: `tag:${field.key}`,
    type: 'toggle',
    label: field.label || getOsmTagLabel(field.key),
    icon: TagIcon,
    defaultValue: false,
    isAvailable: () => true,
    match: (place, active: boolean) => {
      if (!active) return true
      return place.tags?.[field.key] === 'yes'
    },
    toServerFilter: (active: boolean) =>
      active ? { [`tag:${field.key}`]: 'yes' } : null,
  }
}

function allComboOptions(options: Record<string, string | { title: string }>): FilterOption[] {
  return Object.entries(options)
    .map(([k, label]) => ({
      label: getOptionLabel(label) || formatTagLabel(k),
      value: k,
    }))
}

function createComboFilter(field: FieldDefinition): FilterDef {
  const options = field.options || {}
  return {
    id: `tag:${field.key}`,
    type: 'select',
    label: getOsmTagLabel(field.key),
    icon: TagIcon,
    defaultValue: null,
    isAvailable: () => true,
    getOptions: () => allComboOptions(options),
    match: (place, value: string | null) => {
      if (!value) return true
      return place.tags?.[field.key] === value
    },
    toServerFilter: (value: string | null) =>
      value ? { [`tag:${field.key}`]: value } : null,
  }
}

function createSemiComboFilter(field: FieldDefinition): FilterDef {
  const options = field.options || {}
  return {
    id: `tag:${field.key}`,
    type: 'multi-select',
    label: getOsmTagLabel(field.key),
    icon: TagIcon,
    defaultValue: [],
    isAvailable: () => true,
    getOptions: () => allComboOptions(options),
    match: (place, selected: string[]) => {
      if (!selected.length) return true
      const val = place.tags?.[field.key]
      if (!val) return false
      const placeValues = val.split(';').map(v => v.trim())
      return selected.some(s => placeValues.includes(s))
    },
  }
}

export const sortDefinitions = (t: Translate): SortDef[] => [
  {
    id: 'relevance',
    label: t('search.sort.relevance'),
    isAvailable: () => true,
    compare: () => 0,
    serverValue: 'relevance',
  },
  {
    id: 'distance',
    label: t('search.sort.distance'),
    isAvailable: () => true,
    compare: (a, b, { mapCenter }) => {
      const distA = turf.distance(mapCenter, placeCenter(a))
      const distB = turf.distance(mapCenter, placeCenter(b))
      return distA - distB
    },
    serverValue: 'distance',
  },
  {
    id: 'rating',
    label: t('search.sort.rating'),
    isAvailable: (places) =>
      places.some(p => p.ratings?.rating?.value != null),
    compare: (a, b) => {
      const rA = a.ratings?.rating?.value ?? -1
      const rB = b.ratings?.rating?.value ?? -1
      return rB - rA
    },
  },
]
