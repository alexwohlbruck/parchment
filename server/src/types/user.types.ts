import type { User as UserRow } from '../schema/users.schema'
import type { Role } from '../schema/roles.schema'
import type { Permission } from '../schema/permissions.schema'

export type { Role }

/** The fields every user response carries. */
export type UserProfile = Pick<
  UserRow,
  'id' | 'email' | 'firstName' | 'lastName' | 'alias' | 'picture'
>

/** The signed-in user, as sign-in and the current-session lookup send it. */
export type SessionUser = UserProfile & Pick<UserRow, 'onboardingCompletedAt'>

export type RoleSummary = Pick<Role, 'id' | 'name'>

/** A user as the admin create and update routes return it. */
export type AdminUser = UserProfile &
  Pick<UserRow, 'createdAt' | 'onboardingCompletedAt'> & {
    roles: RoleSummary[]
  }

/** A row of the admin user list. */
export type UserSummary = UserProfile &
  Pick<UserRow, 'createdAt' | 'onboardingCompletedAt'> & {
    roles: RoleSummary[]
    sessionCount: number
  }

/** One user as the admin detail page loads it. */
export type UserDetail = UserProfile &
  Pick<UserRow, 'createdAt'> & {
    roles: Array<Pick<Role, 'id' | 'name' | 'description'>>
    permissions: Array<Pick<Permission, 'id' | 'name'>>
    sessionCount: number
  }

/** One role as the admin detail page loads it. */
export type RoleDetail = Role & {
  permissions: Array<Pick<Permission, 'id' | 'name'> & { isDefault: boolean }>
  users: Array<Pick<UserRow, 'id' | 'firstName' | 'lastName' | 'email' | 'picture'>>
}

/** One permission as the admin detail page loads it. */
export type PermissionDetail = Permission & { roles: Role[] }
