import { beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { nextTick } from 'vue'
import type { Layer, LayerGroup } from '@/types/map.types'

const crud = {
  getLayers: vi.fn(),
  getLayerGroups: vi.fn(),
  getDefaultTemplates: vi.fn(),
  getDefaultUserState: vi.fn(),
  reorderLayers: vi.fn(),
  upsertDefaultUserState: vi.fn(),
  updateLayer: vi.fn(),
}

vi.mock('@/services/layers/core/layer-crud.service', () => ({
  useLayerCrudService: () => crud,
}))
vi.mock('@/services/layers/layers.service', () => ({
  useLayersService: () => ({}),
}))

const serverUrl = vi.hoisted(() => ({ ref: null as any }))
vi.mock('@/lib/api', async () => {
  const { ref } = await import('vue')
  serverUrl.ref = ref('https://old.example')
  return { api: { get: vi.fn(), post: vi.fn() }, useServerUrl: () => serverUrl.ref }
})

import { useLayersStore } from '@/stores/layers/layers.store'
import { useAuthStore } from '@/stores/auth.store'
import { useIntegrationsStore } from '@/stores/integrations.store'

const layer = (id: string, extra: Partial<Layer> = {}) =>
  ({
    id,
    name: id,
    order: 0,
    groupId: null,
    visible: true,
    showInLayerSelector: true,
    configuration: { id, type: 'line', source: 'composite' },
    ...extra,
  }) as unknown as Layer

const group = (id: string, extra: Partial<LayerGroup> = {}) =>
  ({
    id,
    name: id,
    order: 0,
    parentGroupId: null,
    visible: true,
    showInLayerSelector: true,
    ...extra,
  }) as unknown as LayerGroup

const template = {
  templateId: 'default:roads',
  name: 'Roads',
  showInLayerSelector: true,
  visible: false,
  order: 4,
  configuration: { id: 'roads', type: 'line', source: 'composite' },
}

async function loaded(
  layers: Layer[],
  groups: LayerGroup[] = [],
  state: unknown[] = [],
) {
  crud.getLayers.mockResolvedValue(layers)
  crud.getLayerGroups.mockResolvedValue(groups)
  crud.getDefaultTemplates.mockResolvedValue({ layers: [template], groups: [] })
  crud.getDefaultUserState.mockResolvedValue(state)
  const store = useLayersStore()
  await store.loadLayers()
  return store
}

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
  useAuthStore().me = { id: 'u' } as any
  vi.clearAllMocks()
  crud.reorderLayers.mockResolvedValue(undefined)
  crud.upsertDefaultUserState.mockResolvedValue(undefined)
  crud.updateLayer.mockImplementation(async (_id: string, u: unknown) => u)
  serverUrl.ref.value = 'https://old.example'
})

describe('layers store reordering', () => {
  test('a top-level reorder sends owned rows in one request and templates as state', async () => {
    const store = await loaded([layer('a'), layer('b')], [group('g')])
    await store.handleMainReorder([
      layer('b'),
      group('g'),
      layer('default:roads'),
      layer('a'),
    ])
    expect(crud.reorderLayers).toHaveBeenCalledWith([
      { id: 'b', order: 0, groupId: null },
      { id: 'g', order: 1 },
      { id: 'a', order: 3, groupId: null },
    ])
    expect(crud.upsertDefaultUserState).toHaveBeenCalledWith(
      'default:roads',
      'layer',
      { order: 2, groupId: null },
    )
    expect(store.userLayers.find(l => l.id === 'a')?.order).toBe(3)
    expect(store.userLayers.find(l => l.id === 'default:roads')?.order).toBe(2)
  })

  test('a reorder inside a group files every item under that group', async () => {
    const store = await loaded([layer('a')], [group('g'), group('child')])
    await store.handleMixedGroupReorder('g', [
      group('child'),
      layer('a'),
      layer('default:roads'),
    ])
    expect(crud.reorderLayers).toHaveBeenCalledWith([
      { id: 'child', order: 0 },
      { id: 'a', order: 1, groupId: 'g' },
    ])
    expect(crud.upsertDefaultUserState).toHaveBeenCalledWith(
      'default:roads',
      'layer',
      { order: 2, groupId: 'g' },
    )
    expect(store.userLayers.find(l => l.id === 'a')?.groupId).toBe('g')
    expect(
      store.allLayerGroups.find(g => g.id === 'child')?.parentGroupId,
    ).toBe('g')
  })

  test('a template group is reordered through its parent, not a group id', async () => {
    const store = await loaded([])
    await store.handleMixedGroupReorder('g', [group('default:transit')])
    expect(crud.reorderLayers).not.toHaveBeenCalled()
    expect(crud.upsertDefaultUserState).toHaveBeenCalledWith(
      'default:transit',
      'group',
      { order: 0, parentGroupId: 'g' },
    )
  })

  test('virtual saved-places rows are skipped but keep their slot in the count', async () => {
    const store = await loaded([layer('a')])
    await store.handleMainReorder([layer('virtual:saved-places'), layer('a')])
    expect(crud.reorderLayers).toHaveBeenCalledWith([
      { id: 'a', order: 1, groupId: null },
    ])
  })
})

describe('layers store default projection', () => {
  test('a template shows with its own values until the user state overrides them', async () => {
    const store = await loaded([])
    expect(store.userLayers.find(l => l.id === 'default:roads')).toMatchObject({
      name: 'Roads',
      order: 4,
      visible: false,
      groupId: null,
      enabled: true,
      origin: 'default',
      userId: 'template',
      fadeBasemap: false,
      isSubLayer: false,
    })
  })

  test('user state wins over the template for order, group and visibility', async () => {
    const store = await loaded(
      [],
      [],
      [
        {
          templateId: 'default:roads',
          type: 'layer',
          order: 9,
          groupId: 'g',
          visible: true,
          enabled: false,
        },
      ],
    )
    expect(store.userLayers.find(l => l.id === 'default:roads')).toMatchObject({
      order: 9,
      groupId: 'g',
      visible: true,
      enabled: false,
    })
  })
})

describe('layers store server change', () => {
  test('proxy tile urls on owned layers follow the new server', async () => {
    const proxied = layer('p', {
      configuration: {
        id: 'p',
        type: 'raster',
        source: {
          type: 'raster',
          tiles: ['https://old.example/proxy/tiles/{z}/{x}/{y}'],
        },
      },
    } as unknown as Partial<Layer>)
    const plain = layer('q', {
      configuration: {
        id: 'q',
        type: 'raster',
        source: { type: 'raster', tiles: ['https://old.example/tiles/{z}'] },
      },
    } as unknown as Partial<Layer>)
    await loaded([proxied, plain])
    serverUrl.ref.value = 'https://new.example'
    await nextTick()
    await vi.waitFor(() => expect(crud.updateLayer).toHaveBeenCalled())
    expect(crud.updateLayer).toHaveBeenCalledTimes(1)
    expect(crud.updateLayer.mock.calls[0][0]).toBe('p')
    expect(crud.updateLayer.mock.calls[0][1].configuration.source.tiles).toEqual([
      'https://new.example/proxy/tiles/{z}/{x}/{y}',
    ])
  })
})

describe('layers store signed out', () => {
  test('loads only the default templates', async () => {
    useAuthStore().me = null
    crud.getDefaultTemplates.mockResolvedValue({ layers: [template], groups: [] })

    const store = useLayersStore()
    await store.loadLayers()

    expect(crud.getLayers).not.toHaveBeenCalled()
    expect(crud.getLayerGroups).not.toHaveBeenCalled()
    expect(crud.getDefaultUserState).not.toHaveBeenCalled()
    expect(store.layers.some(l => l.id === 'default:roads')).toBe(true)
  })
})

describe('layers store integration availability', () => {
  test('shows a layer whose integration is configured, even when settings hide it', async () => {
    const integrations = useIntegrationsStore()
    integrations.availableIntegrations = []
    integrations.integrationConfigurations = [{ integrationId: 'barrelman' } as any]
    crud.getLayers.mockResolvedValue([])
    crud.getLayerGroups.mockResolvedValue([])
    crud.getDefaultUserState.mockResolvedValue([])
    crud.getDefaultTemplates.mockResolvedValue({
      layers: [
        { ...template, templateId: 'default:bikes', integrationId: 'barrelman' },
        { ...template, templateId: 'default:photos', integrationId: 'mapillary' },
      ],
      groups: [],
    })

    const store = useLayersStore()
    await store.loadLayers()
    const ids = store.layers.map(l => l.id)

    expect(ids).toContain('default:bikes')
    expect(ids).not.toContain('default:photos')
  })
})

describe('first load without a cache', () => {
  test('says when the layers are there', async () => {
    const store = useLayersStore()
    let deliver!: (templates: unknown) => void
    crud.getDefaultTemplates.mockReturnValue(new Promise(resolve => { deliver = resolve }))
    const loading = store.loadLayers()
    expect(store.isLoadingLayers).toBe(true)
    deliver({ layers: [{ ...template, visible: true }], groups: [] })
    await loading
    expect(store.isLoadingLayers).toBe(false)
    expect(store.layers.map(l => l.id)).toContain('default:roads')
  })
})
