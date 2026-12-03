import { beforeEach, describe, test, expect, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { toRaw } from 'vue'

vi.mock('vue-router', () => ({ useRoute: () => ({ query: {} }) }))
vi.mock('vue-i18n', () => ({ useI18n: () => ({ t: (key: string) => key }) }))
vi.mock('@/stores/integrations.store', async () => {
  const { defineStore } = await import('pinia')
  const { ref } = await import('vue')
  return {
    useIntegrationsStore: defineStore('integrations', () => ({ allIntegrations: ref<unknown[]>([]) })),
  }
})

import { useIntegrationsStore } from '@/stores/integrations.store'
import { useIntegrationFilters, type SortField } from './useIntegrationFilters'

beforeEach(() => setActivePinia(createPinia()))

import {
  IntegrationCapabilityId,
  IntegrationId,
  IntegrationScope,
} from '@/types/integrations.types'
import type {
  IntegrationDefinition,
  IntegrationRecord,
} from '@/types/integrations.types'

function makeDef(
  overrides: Partial<IntegrationDefinition> = {},
): IntegrationDefinition {
  return {
    id: 'test' as IntegrationId,
    name: 'Test',
    description: '',
    color: '#000',
    capabilities: [],
    paid: false,
    cloud: false,
    configSchema: 'apiKeySchema',
    scope: [],
    ...overrides,
  } as IntegrationDefinition
}

function makeRecord(
  overrides: Partial<IntegrationRecord> = {},
): IntegrationRecord {
  return {
    id: 'rec-1',
    userId: null,
    integrationId: 'test' as IntegrationId,
    config: {},
    capabilities: [],
    createdAt: new Date(),
    updatedAt: new Date(),
    ...overrides,
  } as IntegrationRecord
}

type IntegrationItem = { integration: IntegrationDefinition; config?: IntegrationRecord }

type Filters = ReturnType<typeof useIntegrationFilters>

const filterRef = (filters: Filters, name: string) =>
  ({
    capability: filters.selectedCapabilities,
    cost: filters.costFilter,
    hosting: filters.hostingFilter,
    status: filters.statusFilter,
  })[name]!

/** Runs `items` through the shipped composable in their given order, with `apply` setting the filters. */
function filtered(items: IntegrationItem[], apply: (filters: Filters) => void): IntegrationItem[] {
  const entries = new Map(items.map(item => [{ ...item, scope: IntegrationScope.SYSTEM }, item]))
  ;(useIntegrationsStore() as unknown as { allIntegrations: unknown[] }).allIntegrations = [...entries.keys()]
  const filters = useIntegrationFilters(IntegrationScope.SYSTEM)
  filters.sortField.value = 'popularity'
  apply(filters)
  return filters.filteredIntegrations.value.map(entry => entries.get(toRaw(entry) as never)!)
}

const filterBy = (name: string) => (items: IntegrationItem[], values: string[]) =>
  filtered(items, filters => (filterRef(filters, name).value = values))

const filterByCapabilities = filterBy('capability')
const filterByCost = filterBy('cost')
const filterByHosting = filterBy('hosting')
const filterByStatus = filterBy('status')

function sortItems(items: IntegrationItem[], field: SortField, ascending: boolean): IntegrationItem[] {
  return filtered(items, filters => {
    filters.sortField.value = field
    filters.sortAscending.value = ascending
  })
}

function toggleFilter(filter: string, arr: string[], value: string): string[] {
  const filters = useIntegrationFilters(IntegrationScope.SYSTEM)
  filterRef(filters, filter).value = arr
  filters.toggleFilter(filter, value)
  return filterRef(filters, filter).value
}

const mapbox: IntegrationItem = {
  integration: makeDef({
    id: IntegrationId.MAPBOX,
    name: 'Mapbox',
    capabilities: [IntegrationCapabilityId.MAP_ENGINE, IntegrationCapabilityId.GEOCODING],
    paid: true,
    cloud: true,
    scope: [IntegrationScope.SYSTEM],
  }),
  config: makeRecord({ id: 'rec-mapbox', integrationId: IntegrationId.MAPBOX, updatedAt: new Date('2025-06-01') }),
}

const nominatim: IntegrationItem = {
  integration: makeDef({
    id: IntegrationId.NOMINATIM,
    name: 'Nominatim',
    capabilities: [IntegrationCapabilityId.GEOCODING],
    paid: false,
    cloud: false,
    scope: [IntegrationScope.SYSTEM],
  }),
}

const foursquare: IntegrationItem = {
  integration: makeDef({
    id: IntegrationId.FOURSQUARE,
    name: 'Foursquare',
    capabilities: [IntegrationCapabilityId.SEARCH, IntegrationCapabilityId.PLACE_INFO],
    paid: true,
    cloud: true,
    scope: [IntegrationScope.SYSTEM, IntegrationScope.USER],
  }),
  config: makeRecord({ id: 'rec-fsq', integrationId: IntegrationId.FOURSQUARE, updatedAt: new Date('2025-08-15') }),
}

const allItems: IntegrationItem[] = [mapbox, nominatim, foursquare]

describe('toggleFilter', () => {
  test('adds value when not present (multi-select filter)', () => {
    expect(toggleFilter('capability', [], 'search')).toEqual(['search'])
  })

  test('removes value when present', () => {
    expect(toggleFilter('capability', ['search', 'geocoding'], 'search')).toEqual(['geocoding'])
  })

  test('is idempotent for add then remove', () => {
    const a = toggleFilter('capability', [], 'x')
    const b = toggleFilter('capability', a, 'x')
    expect(b).toEqual([])
  })

  test('exclusive filter swaps value instead of adding', () => {
    expect(toggleFilter('cost', ['free'], 'paid')).toEqual(['paid'])
  })

  test('exclusive filter still toggles off when clicking same value', () => {
    expect(toggleFilter('cost', ['paid'], 'paid')).toEqual([])
  })

  test('multi-select filter accumulates values', () => {
    expect(toggleFilter('capability', ['search'], 'geocoding')).toEqual(['search', 'geocoding'])
  })
})

describe('filterByCapabilities', () => {
  test('returns all items when no capabilities selected', () => {
    expect(filterByCapabilities(allItems, [])).toHaveLength(3)
  })

  test('filters to items that have the selected capability', () => {
    const result = filterByCapabilities(allItems, [IntegrationCapabilityId.GEOCODING])
    expect(result.map(i => i.integration.id)).toEqual([IntegrationId.MAPBOX, IntegrationId.NOMINATIM])
  })

  test('uses AND logic — items must have ALL selected capabilities', () => {
    const result = filterByCapabilities(allItems, [
      IntegrationCapabilityId.MAP_ENGINE,
      IntegrationCapabilityId.GEOCODING,
    ])
    expect(result).toHaveLength(1)
    expect(result[0].integration.id).toBe(IntegrationId.MAPBOX)
  })

  test('returns empty when no items match all capabilities', () => {
    const result = filterByCapabilities(allItems, [
      IntegrationCapabilityId.MAP_ENGINE,
      IntegrationCapabilityId.SEARCH,
    ])
    expect(result).toHaveLength(0)
  })
})

describe('filterByCost', () => {
  test('returns all items when filter is empty', () => {
    expect(filterByCost(allItems, [])).toHaveLength(3)
  })

  test('filters to paid integrations', () => {
    const result = filterByCost(allItems, ['paid'])
    expect(result.every(i => i.integration.paid)).toBe(true)
    expect(result).toHaveLength(2)
  })

  test('filters to free integrations', () => {
    const result = filterByCost(allItems, ['free'])
    expect(result.every(i => !i.integration.paid)).toBe(true)
    expect(result).toHaveLength(1)
  })
})

describe('filterByHosting', () => {
  test('returns all when empty', () => {
    expect(filterByHosting(allItems, [])).toHaveLength(3)
  })

  test('filters to cloud integrations', () => {
    const result = filterByHosting(allItems, ['cloud'])
    expect(result.every(i => i.integration.cloud)).toBe(true)
  })

  test('filters to self-hosted integrations', () => {
    const result = filterByHosting(allItems, ['selfHosted'])
    expect(result.every(i => !i.integration.cloud)).toBe(true)
  })
})

describe('filterByStatus', () => {
  test('returns all when empty', () => {
    expect(filterByStatus(allItems, [])).toHaveLength(3)
  })

  test('filters to connected integrations', () => {
    const result = filterByStatus(allItems, ['connected'])
    expect(result.every(i => !!i.config)).toBe(true)
    expect(result).toHaveLength(2)
  })

  test('filters to not-connected integrations', () => {
    const result = filterByStatus(allItems, ['notConnected'])
    expect(result.every(i => !i.config)).toBe(true)
    expect(result).toHaveLength(1)
  })
})

describe('sortItems', () => {
  test('alphabetical ascending', () => {
    const result = sortItems(allItems, 'alphabetical', true)
    expect(result.map(i => i.integration.name)).toEqual(['Foursquare', 'Mapbox', 'Nominatim'])
  })

  test('alphabetical descending', () => {
    const result = sortItems(allItems, 'alphabetical', false)
    expect(result.map(i => i.integration.name)).toEqual(['Nominatim', 'Mapbox', 'Foursquare'])
  })

  test('date modified puts most recently updated first', () => {
    const result = sortItems(allItems, 'dateModified', true)
    // Foursquare (Aug 2025) > Mapbox (Jun 2025) > Nominatim (no config, 0)
    expect(result.map(i => i.integration.name)).toEqual(['Foursquare', 'Mapbox', 'Nominatim'])
  })

  test('date modified descending reverses order', () => {
    const result = sortItems(allItems, 'dateModified', false)
    expect(result.map(i => i.integration.name)).toEqual(['Nominatim', 'Mapbox', 'Foursquare'])
  })

  test('popularity ascending preserves original order', () => {
    const result = sortItems(allItems, 'popularity', true)
    expect(result.map(i => i.integration.name)).toEqual(['Mapbox', 'Nominatim', 'Foursquare'])
  })

  test('popularity descending reverses original order', () => {
    const result = sortItems(allItems, 'popularity', false)
    expect(result.map(i => i.integration.name)).toEqual(['Foursquare', 'Nominatim', 'Mapbox'])
  })
})

describe('combined filters', () => {
  test('capability + cost filters stack', () => {
    let result = filterByCapabilities(allItems, [IntegrationCapabilityId.GEOCODING])
    result = filterByCost(result, ['free'])
    expect(result).toHaveLength(1)
    expect(result[0].integration.id).toBe(IntegrationId.NOMINATIM)
  })

  test('status + hosting filters stack', () => {
    let result = filterByStatus(allItems, ['connected'])
    result = filterByHosting(result, ['cloud'])
    expect(result).toHaveLength(2)
  })

  test('all filters active narrows to specific item', () => {
    let result = filterByCapabilities(allItems, [IntegrationCapabilityId.SEARCH])
    result = filterByCost(result, ['paid'])
    result = filterByHosting(result, ['cloud'])
    result = filterByStatus(result, ['connected'])
    expect(result).toHaveLength(1)
    expect(result[0].integration.id).toBe(IntegrationId.FOURSQUARE)
  })

  test('conflicting filters produce empty results', () => {
    let result = filterByCost(allItems, ['free'])
    result = filterByHosting(result, ['cloud'])
    expect(result).toHaveLength(0)
  })
})
