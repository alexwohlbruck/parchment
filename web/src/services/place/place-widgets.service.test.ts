import { beforeEach, describe, expect, test, vi } from 'vitest'
import { api } from '@/lib/api'
import { fetchWidget } from './place-widgets.service'
import { fetchStreetImageryPreview } from './street-imagery.service'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn() } }))

beforeEach(() => vi.clearAllMocks())

describe('fetchWidget', () => {
  test('asks for the widget type with its params and abort signal', async () => {
    const widget = { type: 'transit', data: { value: 1 }, sources: [] }
    vi.mocked(api.get).mockResolvedValueOnce({ data: widget })
    const { signal } = new AbortController()
    expect(await fetchWidget('transit', { lat: '1', window: '120' }, signal)).toBe(widget)
    expect(api.get).toHaveBeenCalledWith('/places/widgets/transit', {
      params: { lat: '1', window: '120' },
      signal,
    })
  })
})

describe('fetchStreetImageryPreview', () => {
  test('asks by coordinate and returns the preview', async () => {
    const preview = { url: 'x' }
    vi.mocked(api.get).mockResolvedValueOnce({ data: { preview } })
    const { signal } = new AbortController()
    expect(await fetchStreetImageryPreview(1, 2, signal)).toBe(preview)
    expect(api.get).toHaveBeenCalledWith('/places/street-imagery', {
      params: { lat: 1, lng: 2 },
      signal,
    })
  })
})
