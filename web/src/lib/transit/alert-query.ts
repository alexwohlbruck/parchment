import { splitFeedId } from '@/lib/transit/transit-alerts'

export interface AlertQuery {
  /** Feed the ids below belong to. Ids are feed-local and mean nothing without it. */
  feedId?: string
  routeIds?: string[]
  stopIds?: string[]
  tripIds?: string[]
  /** Also return alerts whose active period hasn't opened yet. */
  includeUpcoming?: boolean
}

/** Stable key for a query, so the same question hits the same cache slot. */
export function alertQueryKey(query: AlertQuery): string {
  const list = (ids?: string[]) => [...(ids ?? [])].sort().join(',')
  return [
    query.feedId ?? '',
    list(query.routeIds),
    list(query.stopIds),
    list(query.tripIds),
    query.includeUpcoming ? 'u' : '',
  ].join('|')
}

/** What this leg is, in the terms an alert feed is keyed by. */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function alertQueryForSegment(seg: any): {
  feedId: string
  routeIds: string[]
  stopIds: string[]
  tripIds: string[]
} | null {
  const td = seg.transitDetails
  const routeId: string | undefined = td?.route?.id
  if (!routeId) return null

  const { feedId, localId } = splitFeedId(routeId)
  if (!feedId) return null

  const local = (id?: string) => (id ? splitFeedId(id).localId : null)

  // Interchangeable lines (the 4 and the 5) are one leg to the rider, so an
  // alert on either of them belongs on this card.
  const routeIds = [
    localId,
    ...((td?.routeOptions ?? []) as Array<{ id?: string }>)
      .map((r) => local(r.id))
      .filter(Boolean) as string[],
  ]

  const stopIds = [
    td?.departureStop?.id,
    ...((td?.stops ?? []) as Array<{ id?: string }>).map((s) => s.id),
    td?.arrivalStop?.id,
  ]
    .map((id) => local(id))
    .filter(Boolean) as string[]

  const tripIds = [local(td?.trip?.id)].filter(Boolean) as string[]

  return {
    feedId,
    routeIds: [...new Set(routeIds)],
    stopIds: [...new Set(stopIds)],
    tripIds,
  }
}
