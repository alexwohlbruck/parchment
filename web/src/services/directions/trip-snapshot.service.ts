import { api } from '@/lib/api'
import { savedTripKey } from '@/lib/directions/saved-trip'
import type { TripOption } from '@/types/directions.types'
import type { TripRequestQuery } from '@/types/saved-trip.types'

const snapshots = new Map<string, Promise<string>>()

/**
 * Stores this exact trip on the server and returns its `pt` token. A link
 * carrying the token opens the trip as it was planned, on any device, for
 * 30 days, however schedules have moved since. One request per trip.
 */
export function snapshotTrip(request: TripRequestQuery, trip: TripOption): Promise<string> {
  const key = savedTripKey(request, trip)
  let pending = snapshots.get(key)
  if (!pending) {
    pending = api.post<{ id: string }>('/directions/snapshots', { request, trip }).then(({ data }) => data.id)
    pending.catch(() => snapshots.delete(key))
    snapshots.set(key, pending)
  }
  return pending
}

/** The trip a `pt` token holds. Rejects when the token is unknown or expired. */
export async function fetchTripSnapshot(pt: string) {
  const { data } = await api.get(`/directions/snapshots/${pt}`)
  return data.trip
}

/** Records a token already known to hold this trip, such as the one a link opened with. */
export function rememberSnapshot(request: TripRequestQuery, trip: TripOption, pt: string) {
  snapshots.set(savedTripKey(request, trip), Promise.resolve(pt))
}
