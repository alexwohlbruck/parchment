import { describe, expect, test } from 'bun:test'
import { and, eq } from 'drizzle-orm'
import { db } from '../db'
import { permissions } from '../schema/permissions.schema'
import { roleToPermissions } from '../schema/roles-permissions.schema'
import { PermissionId } from '../types/auth.types'
import { syncPermissionsAndRoles } from './sync-permissions'

const rolesWith = async (permissionId: PermissionId) =>
  (await db
    .select({ id: roleToPermissions.roleId })
    .from(roleToPermissions)
    .where(and(eq(roleToPermissions.permissionId, permissionId), eq(roleToPermissions.isDefault, true)))
  ).map(({ id }) => id)

describe('syncPermissionsAndRoles on an existing database', () => {
  test.each([PermissionId.MAP_IMMERSIVE_ENGINE, PermissionId.MAP_RESSEL_ENGINE])(
    'adds %s for admins and nobody else',
    async engine => {
      await syncPermissionsAndRoles()
      // As in a database from before the permission existed.
      await db.delete(roleToPermissions).where(eq(roleToPermissions.permissionId, engine))
      await db.delete(permissions).where(eq(permissions.id, engine))

      await syncPermissionsAndRoles()
      expect(await rolesWith(engine)).toEqual(['admin'])
    },
  )
})
