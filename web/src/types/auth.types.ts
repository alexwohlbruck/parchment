export * from '@server/types/auth.types'
import type { Passkey as PasskeyRow } from '@server/schema/passkeys.schema'
import type { Serialized } from '@server/types/wire.types'
import type { ClientRow } from '@/types/row.types'
import type {
  Role as ServerRole,
  RoleDetail as ServerRoleDetail,
  RoleSummary as ServerRoleSummary,
  SessionUser,
  UserDetail as ServerUserDetail,
  UserProfile,
  UserSummary as ServerUserSummary,
} from '@server/types/user.types'

export type Passkey = Serialized<PasskeyRow>

export type Role = ServerRole
export type RoleSummary = ServerRoleSummary
export type RoleDetail = Serialized<ServerRoleDetail>
export type UserSummary = Serialized<ServerUserSummary>
export type UserDetail = Serialized<ServerUserDetail>

/**
 * A user from any endpoint. Every one sends the profile fields; the rest
 * depends on which: the session user adds onboarding state, admin lists and
 * the admin detail add roles and a session count.
 */
export type User = ClientRow<UserProfile> &
  Partial<Serialized<SessionUser>> & {
    roles?: Array<RoleSummary & Partial<Role>>
    sessionCount?: number
  }
