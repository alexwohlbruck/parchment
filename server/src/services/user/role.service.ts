import { eq, inArray } from 'drizzle-orm'
import { db, type Tx } from '../../db'
import { users } from '../../schema/users.schema'
import { usersToRoles } from '../../schema/users-roles.schema'
import { roles } from '../../schema/roles.schema'
import { permissions } from '../../schema/permissions.schema'
import { roleToPermissions } from '../../schema/roles-permissions.schema'

export function listRoles() {
  return db.select().from(roles)
}

export async function findRole(id: string) {
  const [role] = await db.select().from(roles).where(eq(roles.id, id)).limit(1)
  return role
}

export async function roleIdTaken(id: string): Promise<boolean> {
  const [existing] = await db
    .select({ id: roles.id })
    .from(roles)
    .where(eq(roles.id, id))
    .limit(1)
  return !!existing
}

export function listRolePermissions(roleId: string) {
  return db
    .select({
      id: permissions.id,
      name: permissions.name,
      isDefault: roleToPermissions.isDefault,
    })
    .from(roleToPermissions)
    .innerJoin(permissions, eq(roleToPermissions.permissionId, permissions.id))
    .where(eq(roleToPermissions.roleId, roleId))
}

export function listRoleUsers(roleId: string) {
  return db
    .select({
      id: users.id,
      firstName: users.firstName,
      lastName: users.lastName,
      email: users.email,
      picture: users.picture,
    })
    .from(usersToRoles)
    .innerJoin(users, eq(usersToRoles.userId, users.id))
    .where(eq(usersToRoles.roleId, roleId))
}

export async function permissionIdsExist(ids: string[]): Promise<boolean> {
  const existing = await db
    .select({ id: permissions.id })
    .from(permissions)
    .where(inArray(permissions.id, ids))
  return existing.length === ids.length
}

export async function insertRole(role: { id: string; name: string; description?: string }) {
  const [created] = await db
    .insert(roles)
    .values({
      id: role.id,
      name: role.name,
      description: role.description ?? '',
      isDefault: false,
    })
    .returning()
  return created
}

export async function grantRolePermissions(roleId: string, permissionIds: string[]): Promise<void> {
  await db.insert(roleToPermissions).values(
    permissionIds.map((permId) => ({
      roleId,
      permissionId: permId,
      isDefault: false,
    })),
  )
}

export async function clearRolePermissions(roleId: string): Promise<void> {
  await db.delete(roleToPermissions).where(eq(roleToPermissions.roleId, roleId))
}

export async function updateRole(id: string, patch: { name?: string; description?: string }) {
  const [updated] = await db
    .update(roles)
    .set({
      ...(patch.name !== undefined && { name: patch.name }),
      ...(patch.description !== undefined && {
        description: patch.description,
      }),
    })
    .where(eq(roles.id, id))
    .returning()
  return updated
}

export async function deleteRole(id: string): Promise<void> {
  await db.delete(usersToRoles).where(eq(usersToRoles.roleId, id))
  await clearRolePermissions(id)
  await db.delete(roles).where(eq(roles.id, id))
}

export function listPermissions() {
  return db.select().from(permissions)
}

export async function findPermission(id: string) {
  const [perm] = await db
    .select()
    .from(permissions)
    .where(eq(permissions.id, id))
    .limit(1)
  return perm
}

export function listPermissionRoles(permissionId: string) {
  return db
    .select({
      id: roles.id,
      name: roles.name,
      description: roles.description,
      isDefault: roles.isDefault,
    })
    .from(roleToPermissions)
    .innerJoin(roles, eq(roleToPermissions.roleId, roles.id))
    .where(eq(roleToPermissions.permissionId, permissionId))
}

/**
 * Locks every admin assignment, so concurrent demotions or deletions of two
 * admins can't each count the other as the one who remains.
 */
export async function isOnlyAdmin(tx: Pick<Tx, 'select'>, userId: string): Promise<boolean> {
  const admins = await tx
    .select({ userId: usersToRoles.userId })
    .from(usersToRoles)
    .where(eq(usersToRoles.roleId, 'admin'))
    .for('update')
  return admins.length > 0 && admins.every((a) => a.userId === userId)
}

export async function listAdminEmails(): Promise<string[]> {
  const rows = await db
    .select({ email: users.email })
    .from(usersToRoles)
    .innerJoin(users, eq(users.id, usersToRoles.userId))
    .where(eq(usersToRoles.roleId, 'admin'))
  return rows.map((r) => r.email).filter((email): email is string => !!email)
}
