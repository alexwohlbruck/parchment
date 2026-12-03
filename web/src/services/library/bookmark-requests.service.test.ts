import { beforeEach, describe, expect, test, vi } from 'vitest'
import { api } from '@/lib/api'
import {
  fetchBookmarkCollectionIds,
  postBookmark,
  putBookmark,
} from './bookmark-requests.service'

vi.mock('@/lib/api', () => ({ api: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))

beforeEach(() => vi.clearAllMocks())

describe('bookmark requests', () => {
  test('reads the ids of the collections a bookmark is in', async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [{ id: 'c1' }, { id: 'c2' }] })
    expect(await fetchBookmarkCollectionIds('b1')).toEqual(['c1', 'c2'])
    expect(api.get).toHaveBeenCalledWith('/library/bookmarks/b1/collections')
  })

  test('creates and updates a bookmark with the body given', async () => {
    vi.mocked(api.post).mockResolvedValueOnce({ data: { id: 'b1' } })
    vi.mocked(api.put).mockResolvedValueOnce({ data: { id: 'b1', name: 'x' } })
    expect(await postBookmark({ name: 'x', collectionIds: ['c1'] })).toEqual({ id: 'b1' })
    expect(api.post).toHaveBeenCalledWith('/library/bookmarks', {
      name: 'x',
      collectionIds: ['c1'],
    })
    expect(await putBookmark('b1', { collectionIds: ['c2'] })).toEqual({ id: 'b1', name: 'x' })
    expect(api.put).toHaveBeenCalledWith('/library/bookmarks/b1', { collectionIds: ['c2'] })
  })
})
