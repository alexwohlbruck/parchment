import { type RerouteMode } from './reroute.types'
import { type LatLng } from '../lib/geo/polyline-projection'
import type { Place } from './place.types'
import type { CategoryResult } from './search.types'

export interface AlongRouteRequest {
  /** The route still ahead, starting where the traveller is. */
  route: LatLng[]
  mode: RerouteMode
  query?: string
  categories?: string[]
  limit?: number
}

export interface AlongRouteResult {
  place: Place
  /** Metres ahead along the route to where the place is closest. */
  alongDistance: number
  /** Extra seconds the stop adds over staying on the route, when it could be routed. */
  detourSeconds: number | null
}

/** The categories offered for searching ahead, in display order for each way of travelling. */
export type AlongRouteCategories = Record<RerouteMode, AlongRouteCategory[]>

export type AlongRouteCategory = CategoryResult & {
  /** A few words that fit a chip, in sentence case. */
  shortName: string
}
