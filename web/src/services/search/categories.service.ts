import { api } from '@/lib/api'
import type { CategoryResult } from '@/types/search.types'
import type { PlaceCategory } from '@/types/place.types'

export interface PlaceCategoryDefinition {
  id: PlaceCategory
  label: string
  colors: { light: string; dark: string }
}

export async function fetchCategories(): Promise<CategoryResult[]> {
  const response = await api.get<{
    categories: CategoryResult[]
    totalCount: number
  }>('/search/categories', {
    params: { maxResults: 1000 },
  })
  return response.data.categories
}

export async function fetchCategoryPalette(): Promise<PlaceCategoryDefinition[]> {
  const response = await api.get<{ palette: PlaceCategoryDefinition[] }>(
    '/search/categories/palette',
  )
  return response.data.palette
}
