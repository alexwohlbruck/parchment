import { api } from '@/lib/api'
import type { WidgetResponse, WidgetType } from '@/types/place.types'

export async function fetchWidget<T = unknown>(
  type: WidgetType | string,
  params: Record<string, unknown>,
  signal?: AbortSignal,
): Promise<WidgetResponse<T>> {
  const response = await api.get<WidgetResponse<T>>(`/places/widgets/${type}`, {
    params,
    signal,
  })
  return response.data
}
