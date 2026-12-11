import type { DeviceCodeRequest as ServerDeviceCodeRequest, SessionSummary } from '@server/types/auth.types'
import type { Serialized } from '@server/types/wire.types'

export type { CompanionPlatform } from '@server/types/auth.types'

export type Session = Serialized<SessionSummary>
export type DeviceCodeRequest = Serialized<ServerDeviceCodeRequest>
