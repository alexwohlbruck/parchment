import { longestTransitSegment, tripType, type TripTypeSegment } from '@/lib/directions/trip-type'
import type { SelectedMode } from '@/types/trip.types'
import {
  BusIcon,
  FootprintsIcon,
  TrainFrontIcon,
  TramFrontIcon,
  BusFrontIcon,
  ShipIcon,
  CableCarIcon,
  CarTaxiFrontIcon,
  BikeIcon,
  CarFrontIcon,
  SquareParkingIcon,
  TruckIcon,
  TrainFrontTunnelIcon,
  ShuffleIcon,
  TrainIcon,
  PlaneIcon,
  RouteIcon,
  type LucideIcon,
} from 'lucide-vue-next'

/** The mode picker's icons, one per mode a rider can ask for. */
export const MODE_ICONS: Record<SelectedMode, LucideIcon> = {
  multi: ShuffleIcon,
  walking: FootprintsIcon,
  biking: BikeIcon,
  transit: TrainIcon,
  driving: CarFrontIcon,
  rideshare: CarTaxiFrontIcon,
}

/**
 * Map GTFS TransitRouteType values to Lucide icons.
 * These match the `routeType` field on transit segments.
 */
const transitRouteTypeIcons: Record<string, LucideIcon> = {
  rail: TrainFrontIcon,
  subway: TrainFrontTunnelIcon,
  tram: TramFrontIcon,
  bus: BusFrontIcon,
  trolleybus: BusFrontIcon,
  ferry: ShipIcon,
  cable_tram: CableCarIcon,
  aerial_lift: CableCarIcon,
  funicular: CableCarIcon,
  monorail: TrainFrontIcon,
}

/**
 * Map travel modes to default icons.
 * For transit, use `getSegmentIcon()` for route-type-specific icons.
 */
const modeIcons: Record<string, LucideIcon> = {
  walking: FootprintsIcon,
  driving: CarFrontIcon,
  cycling: BikeIcon,
  biking: BikeIcon,
  bikeshare: SquareParkingIcon,
  transit: TrainFrontIcon,
  motorcycle: CarFrontIcon,
  truck: TruckIcon,
  rideshare: CarTaxiFrontIcon,
  flight: PlaneIcon,
  unknown: RouteIcon,
}

/**
 * Map the vehicle types a user can own to icons.
 *
 * Distinct from `modeIcons` above, which is keyed by travel mode — a bike and
 * an e-bike are one mode and two vehicles. Lucide has no moped or scooter
 * glyph, so both borrow the bike.
 */
const vehicleTypeIcons: Record<string, LucideIcon> = {
  car: CarFrontIcon,
  truck: TruckIcon,
  moped: BikeIcon,
  bike: BikeIcon,
  'e-bike': BikeIcon,
  scooter: BikeIcon,
  'e-scooter': BikeIcon,
}

/**
 * Get the icon for a user's vehicle. Falls back to the car, since an unknown
 * vehicle is still a vehicle — a map pin would read as a place instead.
 */
export function getVehicleIcon(vehicleType: string): LucideIcon {
  return vehicleTypeIcons[vehicleType] ?? CarFrontIcon
}

function transitIcon(routeType?: string): LucideIcon {
  if (routeType && transitRouteTypeIcons[routeType]) {
    return transitRouteTypeIcons[routeType]
  }
  return TrainFrontIcon
}

/**
 * Get the icon for a segment, resolving transit route types dynamically.
 * For transit segments, pass the routeType for a specific icon.
 * For non-transit segments, returns the mode-level icon.
 */
export function getSegmentIcon(mode: string, routeType?: string): LucideIcon {
  if (mode === 'transit') {
    return transitIcon(routeType)
  }
  return modeIcons[mode] || FootprintsIcon
}

/**
 * Get the default icon for a travel mode (no route type resolution).
 */
export function getModeIcon(mode: string): LucideIcon {
  return modeIcons[mode] || FootprintsIcon
}

/** The icon a trip's type is shown with: its main transit vehicle, or its mode. */
export function getTripTypeIcon(
  segments: Array<TripTypeSegment & { duration: number }>,
): LucideIcon {
  const { iconMode } = tripType(segments)
  if (iconMode !== 'transit') return getModeIcon(iconMode)
  return getSegmentIcon('transit', longestTransitSegment(segments)?.routeType)
}

/** A live vehicle's icon from its feed's numeric GTFS route_type. */
export function getGtfsVehicleIcon(routeType?: number | string | null): LucideIcon {
  const type = typeof routeType === 'string' ? parseInt(routeType, 10) : routeType
  if (type === 0) return TramFrontIcon
  if (type === 1 || type === 2) return TrainFrontIcon
  if (type === 4) return ShipIcon
  return BusIcon
}
