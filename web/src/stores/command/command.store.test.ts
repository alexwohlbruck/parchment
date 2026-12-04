import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { ref } from 'vue'

vi.mock('vue-router', () => ({ useRouter: () => ({ push: vi.fn() }) }))
vi.mock('vue-i18n', async (importOriginal) => ({
  ...(await importOriginal<typeof import('vue-i18n')>()),
  useI18n: () => ({ t: (key: string) => key, locale: ref('en-US') }),
}))
const permissions = vi.hoisted(() => ({ granted: true }))
vi.mock('@/services/auth/auth.service', () => ({
  useAuthService: () => ({
    confirmAndSignOut: vi.fn(),
    hasPermission: () => permissions.granted,
  }),
}))
vi.mock('@/services/map/map.service', () => ({
  useMapService: () => new Proxy({}, { get: () => vi.fn() }),
}))
vi.mock('@/services/search/search.service', () => ({
  useSearchService: () => ({}),
}))
vi.mock('@/services/search/search-suggestions.service', () => ({
  ASK_OPTION: 'ask',
  FULL_SEARCH_OPTION: 'full-search',
  BROWSE_OPTION_PREFIX: 'browse:',
  RECENT_ASK_PREFIX: 'recent-ask:',
  buildSearchSuggestions: vi.fn(async () => []),
}))
vi.mock('@/services/transit/portolan/portolan-stops.service', () => ({
  ensureStopIndexAt: vi.fn(),
  osmForStop: vi.fn(),
}))
vi.mock('@/services/command/command.service', () => ({
  useCommandService: () => ({}),
}))

import { useCommandStore } from './command.store'
import { useMapStore } from '@/stores/map/map.store'
import { useAskStore } from '@/stores/ask.store'
import { MapEngine } from '@/types/map.types'
import { CommandName } from '@/lib/command/command-name'
import type { Command } from '@/types/command.types'

function describeCommand(command: Command, available: boolean) {
  return {
    id: command.id,
    name: command.name,
    description: command.description,
    keywords: command.keywords,
    category: command.category,
    hotkey: command.hotkey,
    engine: command.engine,
    hasAction: typeof command.action === 'function',
    available,
    arguments: command.arguments?.map((argument) => {
      const items =
        command.id === CommandName.SEARCH ? undefined : argument.getItems()
      return {
        id: argument.id,
        name: argument.name,
        type: argument.type,
        itemKind: argument.itemKind,
        selected: argument.selected?.(),
        items: Array.isArray(items)
          ? items.map((item) => ({
              value: item.value,
              name: item.name,
              description: item.description,
              group: item.group,
            }))
          : undefined,
      }
    }),
  }
}

function registry() {
  const store = useCommandStore()
  return store.commands.map((command) =>
    describeCommand(command, store.commandIsAvailable(command)),
  )
}

describe('command registry', () => {
  beforeEach(() => {
    localStorage.clear()
    permissions.granted = true
    setActivePinia(createPinia())
  })

  it('lists every command, in order, on the default map engine', () => {
    expect(registry()).toMatchSnapshot()
  })

  it('lists every command on the other map engine', () => {
    const mapStore = useMapStore()
    mapStore.settings.engine =
      mapStore.settings.engine === MapEngine.MAPBOX
        ? MapEngine.MAPLIBRE
        : MapEngine.MAPBOX
    expect(registry()).toMatchSnapshot()
  })

  it('lists every command for a user without optional permissions', () => {
    permissions.granted = false
    expect(registry()).toMatchSnapshot()
  })

  it('marks which commands are offered as ask access changes', () => {
    const askStore = useAskStore()
    const offered = () =>
      registry()
        .filter((command) => command.available)
        .map((command) => command.id)
    const before = offered()
    askStore.$patch({ access: null } as never)
    expect({ before, withoutAccess: offered() }).toMatchSnapshot()
  })
})
