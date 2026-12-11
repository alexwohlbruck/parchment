import { api } from '@/lib/api'
import type { DeviceListResponse, RequestAnswer } from '@/types/devices.types'

export async function fetchDevices(): Promise<DeviceListResponse> {
  const { data } = await api.get<DeviceListResponse>('/devices/')
  return data
}

export async function removeDevice(deviceId: string): Promise<void> {
  await api.delete(`/devices/${encodeURIComponent(deviceId)}`)
}

export async function locateDevice(deviceId: string): Promise<RequestAnswer> {
  const { data } = await api.post<RequestAnswer>(
    `/devices/${encodeURIComponent(deviceId)}/locate`,
    undefined,
    { silent: true },
  )
  return data
}
