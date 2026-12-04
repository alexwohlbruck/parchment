import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { isSelfHosted } from '../../config'
import { User } from '../../schema/users.schema'
import { usersToRoles } from '../../schema/users-roles.schema'
import { permissions } from '../../schema/permissions.schema'
import { roleToPermissions } from '../../schema/roles-permissions.schema'
import { roles } from '../../schema/roles.schema'

export async function getPermissions(userId: User['id']) {
  if (isSelfHosted) {
    const allPerms = await db.select({ id: permissions.id }).from(permissions)
    return allPerms.map((p) => p.id)
  }

  // TODO: Optimize this query for Redis caching
  const result = await db
    .select()
    .from(usersToRoles)
    .where(eq(usersToRoles.userId, userId))
    .innerJoin(
      roleToPermissions,
      eq(usersToRoles.roleId, roleToPermissions.roleId),
    )
    .innerJoin(permissions, eq(roleToPermissions.permissionId, permissions.id))

  return result.map(({ permissions }) => permissions.id)
}

export async function getRoles(userId: User['id']) {
  const result = await db
    .select()
    .from(usersToRoles)
    .where(eq(usersToRoles.userId, userId))
    .innerJoin(roles, eq(usersToRoles.roleId, roles.id))

  return result.map(({ roles: role }) => role)
}
