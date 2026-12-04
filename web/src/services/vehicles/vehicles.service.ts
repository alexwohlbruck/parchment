import { api } from '@/lib/api'
import type { UserVehicle } from '@/types/trip.types'

export interface VehicleDraft {
  type: string
  energyType?: string
  name?: string
}

export interface VehicleChanges {
  type?: string
  energyType?: string | null
  name?: string | null
}

export type VehicleLocationSource = 'manual' | 'inferred' | 'tracker'

export async function fetchVehicles(): Promise<UserVehicle[]> {
  const { data } = await api.get<{ vehicles: UserVehicle[] }>('/vehicles/')
  return data.vehicles ?? []
}

export async function createVehicle(draft: VehicleDraft): Promise<UserVehicle> {
  const { data } = await api.post<{ vehicle: UserVehicle }>('/vehicles/', draft)
  return data.vehicle
}

export async function updateVehicle(
  vehicleId: string,
  changes: VehicleChanges,
): Promise<UserVehicle> {
  const { data } = await api.patch<{ vehicle: UserVehicle }>(
    `/vehicles/${vehicleId}`,
    changes,
  )
  return data.vehicle
}

export async function deleteVehicle(vehicleId: string): Promise<void> {
  await api.delete(`/vehicles/${vehicleId}`)
}

export async function activateVehicle(vehicleId: string): Promise<UserVehicle> {
  const { data } = await api.post<{ vehicle: UserVehicle }>(
    `/vehicles/${vehicleId}/activate`,
  )
  return data.vehicle
}

export async function putVehicleLocation(
  vehicleId: string,
  location: { lat: number; lng: number },
  source: VehicleLocationSource,
): Promise<UserVehicle> {
  const { data } = await api.put<{ vehicle: UserVehicle }>(
    `/vehicles/${vehicleId}/location`,
    { lat: location.lat, lng: location.lng, source },
  )
  return data.vehicle
}
