import type { CurrencyAmount, TripResponse, TripSegment, TripStats, Vehicle } from '../../../types/trip.types'
import { metersBetween } from '../../geo/distance'

/** Total fare across legs, or null when currencies disagree. */
export function sumLegFares(trips: TripResponse[]): CurrencyAmount | null {
  let total: CurrencyAmount | null = null
  for (const trip of trips) {
    const cost = trip.tripStats.totalCost
    if (!cost) continue
    if (!total) total = { ...cost }
    else if (total.currency === cost.currency) total.value += cost.value
    else return null
  }
  return total
}

/**
 * Compute total distance in meters from a polyline of {lat, lng} points.
 * Used when MOTIS returns distance=0 for transit legs.
 */
export function pathMeters(
  geometry: Array<{ lat: number; lng: number }> | null,
): number {
  if (!geometry || geometry.length < 2) return 0
  let total = 0
  for (let i = 1; i < geometry.length; i++) {
    total += metersBetween(geometry[i - 1], geometry[i])
  }
  return total
}

/**
 * Calculate trip statistics from segments
 */
export function calculateStats(segments: TripSegment[]): TripStats {
  let totalDuration = 0
  let totalDistance = 0
  let totalCost = 0
  let totalCo2 = 0
  let totalWalkingDistance = 0
  let totalTransfers = 0

  for (const segment of segments) {
    totalDuration += segment.duration
    totalDistance += segment.distance
    totalCost += segment.cost?.value || 0
    totalCo2 += segment.co2 || 0

    if (segment.mode === 'walking') {
      totalWalkingDistance += segment.distance
    }
    if (segment.mode === 'transit') {
      totalTransfers++
    }
  }

  // Transfers = number of boardings - 1 (first boarding isn't a transfer)
  if (totalTransfers > 0) totalTransfers--

  return {
    totalDuration,
    totalDistance,
    totalCost:
      totalCost > 0 ? { value: totalCost, currency: 'USD' } : undefined,
    totalCo2: totalCo2 > 0 ? totalCo2 : undefined,
    totalWalkingDistance:
      totalWalkingDistance > 0 ? totalWalkingDistance : undefined,
    totalTransfers: totalTransfers > 0 ? totalTransfers : undefined,
  }
}

/** CO2 emission factors in kilograms per meter. */
export const CO2_PER_METER: Record<string, number> = {
  walking: 0,
  biking: 0,
  transit: 0.00005, // ~50g/km = 0.05 kg/km
  driving: 0.00024, // ~240g/km = 0.24 kg/km
}

/** Fuel cost per meter for driving (based on ~$3.50/gal, ~25 MPG → ~$0.087/km) */
export const FUEL_COST_PER_METER = 0.000087

/** Driving CO2 (kg/m) by vehicle energy type. Electric uses US grid intensity. */
export const DRIVING_CO2_BY_ENERGY: Record<string, number> = {
  gas: 0.00024,
  diesel: 0.00022,
  hybrid: 0.00015,
  electric: 0.00006,
}

/** Driving energy cost ($/m) by vehicle energy type. */
export const DRIVING_COST_BY_ENERGY: Record<string, number> = {
  gas: 0.000087,
  diesel: 0.000095,
  hybrid: 0.000055,
  electric: 0.00003,
}

/** CO2 per meter for a driving leg, honoring the vehicle's energy type. */
export function drivingCo2PerMeter(vehicle?: Vehicle): number {
  return (
    DRIVING_CO2_BY_ENERGY[vehicle?.energyType ?? ''] ??
    CO2_PER_METER.driving
  )
}

/** Energy cost per meter for a driving leg, honoring the energy type. */
export function drivingCostPerMeter(vehicle?: Vehicle): number {
  return (
    DRIVING_COST_BY_ENERGY[vehicle?.energyType ?? ''] ??
    FUEL_COST_PER_METER
  )
}
