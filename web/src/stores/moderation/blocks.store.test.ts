import { beforeEach, describe, expect, test, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useBlocksStore } from './blocks.store'
import { useAuthStore } from '@/stores/auth.store'
import { api } from '@/lib/api'

vi.mock('@/lib/api', () => ({
  api: { get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

const block = (authorKey: string, id = authorKey) => ({ id, authorKey, label: authorKey, createdAt: '2026-12-01T00:00:00Z' })

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
  vi.clearAllMocks()
})

describe('blocks store', () => {
  test('loads once, and only when signed in', async () => {
    const store = useBlocksStore()
    await store.ensureLoaded()
    expect(api.get).not.toHaveBeenCalled()

    useAuthStore().me = { id: 'u1' } as never
    vi.mocked(api.get).mockResolvedValue({ data: { blocks: [block('osm:7')] } })
    await store.ensureLoaded()
    await store.ensureLoaded()
    expect(api.get).toHaveBeenCalledTimes(1)
    expect(store.isBlocked('osm:7')).toBe(true)
  })

  test('blocking hides the author at once and replaces an older entry', async () => {
    const store = useBlocksStore()
    store.blocks = [block('mangrove:Sam', 'old')]
    vi.mocked(api.post).mockResolvedValueOnce({ data: { block: block('mangrove:Sam', 'new') } })

    await store.block('mangrove:Sam', 'Sam')

    expect(api.post).toHaveBeenCalledWith('/moderation/blocks', { authorKey: 'mangrove:Sam', label: 'Sam' })
    expect(store.blocks.map((b) => b.id)).toEqual(['new'])
    expect(store.isBlocked('mangrove:Sam')).toBe(true)
    expect(store.isBlocked(null)).toBe(false)
  })

  test('unblocking shows the author again', async () => {
    const store = useBlocksStore()
    store.blocks = [block('osm:7', 'b1')]
    vi.mocked(api.delete).mockResolvedValueOnce({})

    await store.unblock('b1')

    expect(api.delete).toHaveBeenCalledWith('/moderation/blocks/b1')
    expect(store.isBlocked('osm:7')).toBe(false)
  })

  test('reported content is hidden from the start and as soon as a report is sent', async () => {
    useAuthStore().me = { id: 'u1' } as never
    vi.mocked(api.get).mockResolvedValue({ data: { blocks: [], reported: ['note:1'] } })
    const store = useBlocksStore()
    await store.ensureLoaded()
    expect(store.isReported('note:1')).toBe(true)

    vi.mocked(api.post).mockResolvedValueOnce({})
    const target = { contentType: 'user', contentId: 'sam@parchment.app', context: {} } as const
    await store.report(target, 'spam')

    expect(api.post).toHaveBeenCalledWith('/moderation/reports', expect.objectContaining({ contentId: 'sam@parchment.app', reason: 'spam' }))
    expect(store.isHidden(target)).toBe(true)
    expect(store.isReported('note:1')).toBe(true)
  })
})
