import type { SessionSummary } from '@server/types/auth.types'
import type { Serialized } from '@server/types/wire.types'

export type Session = Serialized<SessionSummary>
