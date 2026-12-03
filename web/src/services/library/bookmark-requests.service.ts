import { api } from '@/lib/api'
import type { Bookmark, Collection } from '@/types/library.types'

export async function fetchBookmarkCollectionIds(bookmarkId: string): Promise<string[]> {
  const response = await api.get(`/library/bookmarks/${bookmarkId}/collections`)
  return response.data.map((collection: Collection) => collection.id)
}

export async function postBookmark(body: Record<string, unknown>): Promise<Bookmark> {
  const { data } = await api.post<Bookmark>('/library/bookmarks', body)
  return data
}

export async function putBookmark(
  bookmarkId: string,
  body: Record<string, unknown>,
): Promise<Bookmark> {
  const { data } = await api.put<Bookmark>(`/library/bookmarks/${bookmarkId}`, body)
  return data
}
