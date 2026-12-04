import { api } from '@/lib/api'

/** The path a route's vehicles follow, as [lng, lat] pairs; empty when the feed has none. */
export async function fetchRouteShape(
  feedId: string,
  routeId: string,
): Promise<[number, number][]> {
  const { data } = await api.get<{ coordinates: [number, number][] }>(
    '/transit/shapes',
    { params: { feedId, routeId } },
  )
  return data.coordinates ?? []
}
