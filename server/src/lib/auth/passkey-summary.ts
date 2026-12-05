import type { Passkey } from '../../schema/passkeys.schema'
import type { PasskeySummary } from '../../types/passkey.types'

export function toPasskeySummary(passkey: Passkey): PasskeySummary {
  return {
    id: passkey.id,
    name: passkey.name,
    deviceType: passkey.deviceType,
    backedUp: passkey.backedUp,
    createdAt: passkey.createdAt,
  }
}
