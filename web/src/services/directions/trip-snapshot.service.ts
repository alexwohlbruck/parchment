import { api } from '@/lib/api'
import type { TripOption } from '@/types/directions.types'
import type { TripRequestQuery } from '@/types/saved-trip.types'

/**
 * Stores this exact trip on the server and returns its `pt` token. A link
 * carrying the token opens the trip as it was planned, on any device, for
 * 30 days, however schedules have moved since.
 */
export async function snapshotTrip(request: TripRequestQuery, trip: TripOption): Promise<string> {
  const { data } = await api.post<{ id: string }>('/directions/trips', { request, trip })
  return data.id
}
