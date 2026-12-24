import type { ManeuverKind } from '@/lib/directions/maneuver'
import type { HazardTone } from '@/lib/guidance/hazard-callouts'
import type { NavRoute } from '@/lib/guidance/nav-route'
import type { CalloutSide } from '@/lib/guidance/turn-callout'
import type { VehicleModel } from '@/lib/guidance/vehicle-indicator'
import type { RouteSpan } from '@/lib/map-decks/deck.types'
import type { RouteHazardKind } from '@/types/directions.types'

export interface TurnBubble { at: number; side: CalloutSide; kind: ManeuverKind; text: string; color: string }
export interface HazardBubble { at: number; kind: RouteHazardKind; tone: HazardTone; text: string | null }

/** The navigated route as one map engine draws it. */
export interface GuidanceRoute {
  setRoute(route: NavRoute): void
  /** Browsing the route rather than following it. */
  setOverview(overview: boolean): void
  /** `travelled`, and the bubbles for the next turn and hazards at their route distance; cheap to call often. */
  update(travelled: number, callout: TurnBubble | null, hazards: HazardBubble[]): void
  /** The next turn's bubble as drawn on screen. */
  turnCalloutOnScreen(): { box: DOMRect; text: string } | null
  /** Leaves the stretches laid over bridge decks to them. */
  setHidden(spans: RouteSpan[]): void
  destroy(): void
}

export interface VehiclePlace {
  lng: number
  lat: number
  /** Degrees clockwise from north. */
  bearing: number
  /** Metres along the navigated route, while on it. */
  along?: number
}

/** A 3D vehicle the map engine itself draws. */
export interface GuidanceVehicle {
  show(model: VehicleModel | null, color: string): void
  move(place: VehiclePlace): void
}
