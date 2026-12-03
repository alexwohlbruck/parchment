/** One leg of an open itinerary, in the terms the tiles are keyed by. */
export interface PortolanTripLeg {
  /** Portolan's own tokens for the line the leg rides — resolved, never a
   *  bare GTFS id, for the reason portolanRouteToken exists. Several when
   *  the leg is one ride to the rider and two lines to the feed (the 4 and
   *  the 5). */
  routes: string[]
  /** Every stop the leg calls at, in order, [lng, lat]. */
  stops: [number, number][]
}

/** A stop on a drawn route: its name, and the bullets its label carries. */
export interface PortolanDrawnStop {
  name: string
  lng: number
  lat: number
  /** In display order — the same bullets the panel beside the map shows. */
  bullets: { label: string; color?: string | null; shape?: string }[]
}

/**
 * A line no pyramid draws, handed over by the caller to draw in portolan's own
 * style, through the same station layers, images and isolated-line paint.
 */
export interface PortolanDrawnRoute {
  /** `#rrggbb` or bare hex; null for a feed that publishes none. */
  color: string | null
  /** The line itself, or null when the caller draws its own (a trip's
   *  polyline). */
  coordinates: [number, number][] | null
  stops: PortolanDrawnStop[]
}
