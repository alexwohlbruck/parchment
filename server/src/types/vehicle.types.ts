export interface UserVehicleDto {
  id: string
  type: string
  energyType: string | null
  name: string | null
  isActive: boolean
  lastKnownLocation: { lat: number; lng: number } | null
  locationSource: string
  locationUpdatedAt: string | null
  createdAt: string | null
  updatedAt: string | null
}
