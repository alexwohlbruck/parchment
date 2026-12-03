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
