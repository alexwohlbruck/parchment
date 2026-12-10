export type {
  DeviceFormFactor,
  DevicePlatform,
  DeviceWire,
  PushAvailability,
  RequestReason,
  RequestStatus,
} from '@server/types/devices.types'
import type { DeviceWire, PushAvailability, RequestAnswer as ServerAnswer } from '@server/types/devices.types'
import type { Serialized } from '@server/types/wire.types'

export type RequestAnswer = Serialized<ServerAnswer>

export interface DeviceListResponse {
  devices: DeviceWire[]
  primaryDeviceId: string | null
  push: PushAvailability
}
