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
 * A line no pyramid draws, handed over by the caller to draw in
 * portolan's own style.
 *
 * A bus in a city with no pyramid still has a shape and stops, and used to
 * get a separate overlay of its own: a thin line, hollow circles, names off
 * to the right and no bullets — a different map from the one every
 * pyramid-covered line opens on. Drawn here, it goes through the same
 * station layers, dot and bullet-strip images and isolated-line paint as
 * the tiles' own stations, so a line looks the same whether or not a
 * pyramid knows it.
 */
export interface PortolanDrawnRoute {
  /** `#rrggbb` or bare hex; null for a feed that publishes none. */
  color: string | null
  /** The line itself, or null when the caller draws its own (a trip's
   *  polyline). */
  coordinates: [number, number][] | null
  stops: PortolanDrawnStop[]
}
