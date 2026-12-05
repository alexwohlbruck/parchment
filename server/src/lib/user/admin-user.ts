import type { User } from '../../schema/users.schema'
import type { AdminUser, RoleSummary } from '../../types/user.types'

export function toAdminUser(user: User & { roles: RoleSummary[] }): AdminUser {
  return {
    id: user.id,
    email: user.email,
    firstName: user.firstName,
    lastName: user.lastName,
    alias: user.alias,
    picture: user.picture,
    createdAt: user.createdAt,
    onboardingCompletedAt: user.onboardingCompletedAt,
    roles: user.roles.map(({ id, name }) => ({ id, name })),
  }
}
