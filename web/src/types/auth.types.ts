export * from '@server/types/auth.types'
import type { Passkey as PasskeyRow } from '@server/schema/passkeys.schema'
import type { Serialized } from '@server/types/wire.types'

export type Passkey = Serialized<PasskeyRow>

export type Role = {
  id: string
  name: string
  description: string
  createdAt: string
  updatedAt: string
}

export type User = {
  id: string
  email: string
  emailVerified: boolean
  firstName?: string
  lastName?: string
  alias?: string | null
  picture?: string
  onboardingCompletedAt?: string | null
  roles?: Role[]
  sessionCount?: number
}

