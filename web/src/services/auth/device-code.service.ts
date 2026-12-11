import { api } from '@/lib/api'
import type { DeviceCodeRequest } from '@/types/session.types'

const path = (userCode: string) => `/auth/device-codes/${encodeURIComponent(userCode)}`

/** The watch waiting on this code; rejects with a 404 when the code is wrong or spent. */
export async function describeDeviceCode(userCode: string): Promise<DeviceCodeRequest> {
  const { data } = await api.get<DeviceCodeRequest>(path(userCode), { silent: true })
  return data
}

export async function approveDeviceCode(userCode: string): Promise<void> {
  await api.post(`${path(userCode)}/approve`, undefined, { silent: true })
}

export async function denyDeviceCode(userCode: string): Promise<void> {
  await api.post(`${path(userCode)}/deny`, undefined, { silent: true })
}
