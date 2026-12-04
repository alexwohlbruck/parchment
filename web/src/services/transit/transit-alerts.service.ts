import { api } from '@/lib/api'
import type { AlertQuery } from '@/lib/transit/alert-query'
import type { ServiceAlert, ServiceAlertsResponse } from '@/types/transit.types'

export async function fetchServiceAlerts(query: AlertQuery): Promise<ServiceAlert[]> {
  const params: Record<string, string> = {}
  if (query.feedId) params.feedId = query.feedId
  if (query.routeIds?.length) params.routeIds = query.routeIds.join(',')
  if (query.stopIds?.length) params.stopIds = query.stopIds.join(',')
  if (query.tripIds?.length) params.tripIds = query.tripIds.join(',')
  if (query.includeUpcoming) params.includeUpcoming = 'true'

  const response = await api.get<ServiceAlertsResponse>('/transit/alerts', { params })
  return response.data?.alerts ?? []
}
