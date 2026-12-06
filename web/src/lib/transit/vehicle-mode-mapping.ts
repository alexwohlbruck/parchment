import type { VehicleType } from '@/types/trip.types'

/**
 * Maps vehicle types to their routing mode.
 * Mirrors server/src/lib/directions/vehicle-routing-mode.ts.
 */
export const VEHICLE_ROUTING_MODE: Record<VehicleType, 'driving' | 'biking'> = {
  car: 'driving',
  truck: 'driving',
  moped: 'driving',
  bike: 'biking',
  'e-bike': 'biking',
  scooter: 'biking',
  'e-scooter': 'biking',
}

/**
 * Get the routing mode for a given vehicle type.
 */
export function getRoutingMode(vehicleType: string): 'driving' | 'biking' {
  return VEHICLE_ROUTING_MODE[vehicleType as VehicleType] ?? 'driving'
}

/**
 * Display names for vehicle types.
 */
export const VEHICLE_TYPE_LABELS: Record<VehicleType, string> = {
  car: 'Car',
  truck: 'Truck',
  moped: 'Moped',
  bike: 'Bike',
  'e-bike': 'E-bike',
  scooter: 'Scooter',
  'e-scooter': 'E-scooter',
}

/** A vehicle's own name, else its type's label. */
export function vehicleDisplayName(vehicle: { name?: string | null; type: VehicleType }): string {
  return vehicle.name || VEHICLE_TYPE_LABELS[vehicle.type] || vehicle.type
}
