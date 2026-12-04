import { and, count, eq, inArray, ne, sql } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { usersToRoles } from '../../schema/users-roles.schema'
import { roles } from '../../schema/roles.schema'
import { sessions } from '../../schema/sessions.schema'
import { permissions } from '../../schema/permissions.schema'
import { roleToPermissions } from '../../schema/roles-permissions.schema'
import { lucia } from '../../lucia'
import { generateId } from '../../lib/id'
import { isUniqueViolation } from '../../lib/db/unique-violation'
import { logger } from '../../lib/logger'
import { clientOrigin } from '../../config/origins.config'
import { PermissionId } from '../../types/auth.types'
import type { Language } from '../../lib/i18n/i18n.types'
import { hasPermission } from '../auth/auth.service'
import { getPermissions, getRoles } from '../auth/permissions.service'
import { sendMail } from '../email/mailer.service'
import { createInitialCollection } from '../library/collections.service'
import { purgeHandle } from '../identity/handle-references.service'
import { closeUserConnections } from '../realtime/registry.service'
import { getUserHandle } from './user.service'

const DEFAULT_PAGE_SIZE = 25
const MAX_PAGE_SIZE = 100

function signinUrl(email: string) {
  const url = new URL('/signin', clientOrigin)
  url.searchParams.set('email', email)
  return url.toString()
}

async function roleIdsExist(roleIds: string[]): Promise<boolean> {
  const existing = await db
    .select({ id: roles.id })
    .from(roles)
    .where(inArray(roles.id, roleIds))
  return existing.length === roleIds.length
}

async function userExists(id: string): Promise<boolean> {
  const [existing] = await db
    .select({ id: users.id })
    .from(users)
    .where(eq(users.id, id))
    .limit(1)
  return !!existing
}

async function otherAdminCount(
  executor: Pick<typeof db, 'select'>,
  userId: string,
): Promise<number> {
  const [row] = await executor
    .select({ count: count() })
    .from(usersToRoles)
    .where(and(eq(usersToRoles.roleId, 'admin'), ne(usersToRoles.userId, userId)))
  return row.count
}

export async function listUsersPage(query: { page?: number; limit?: number }) {
  const page = Math.max(1, query.page ?? 1)
  const limit = Math.min(MAX_PAGE_SIZE, Math.max(1, query.limit ?? DEFAULT_PAGE_SIZE))
  const offset = (page - 1) * limit

  const [totalResult] = await db.select({ total: count() }).from(users)

  const usersResult = await db
    .select({
      id: users.id,
      email: users.email,
      firstName: users.firstName,
      lastName: users.lastName,
      alias: users.alias,
      picture: users.picture,
      createdAt: users.createdAt,
      onboardingCompletedAt: users.onboardingCompletedAt,
      roles: sql`COALESCE(json_agg(json_build_object(
                'id', ${roles.id},
                'name', ${roles.name}
              )) FILTER (WHERE ${roles.id} IS NOT NULL), '[]')`.as('roles'),
    })
    .from(users)
    .leftJoin(usersToRoles, eq(usersToRoles.userId, users.id))
    .leftJoin(roles, eq(usersToRoles.roleId, roles.id))
    .groupBy(users.id)
    .limit(limit)
    .offset(offset)

  const userIds = usersResult.map((u) => u.id)

  const sessionCounts =
    userIds.length > 0
      ? await db
          .select({
            userId: sessions.userId,
            sessionCount: sql<number>`count(*)`.as('session_count'),
          })
          .from(sessions)
          .where(inArray(sessions.userId, userIds))
          .groupBy(sessions.userId)
      : []

  const sessionCountMap = new Map(
    sessionCounts.map((s) => [s.userId, +s.sessionCount]),
  )

  return {
    data: usersResult.map((user) => ({
      ...user,
      sessionCount: sessionCountMap.get(user.id) ?? 0,
    })),
    total: totalResult.total,
    page,
    limit,
  }
}

export interface InviteUserInput {
  inviterId: string
  email: string
  firstName?: string
  lastName?: string
  picture?: string
  roles?: string[]
  /** The invitee has no saved preference yet, so the inviter's language is used. */
  language: Language
}

export type InviteRejection = 'roles-not-owned' | 'invalid-roles' | 'email-taken'

/**
 * Callers with USERS_UPDATE may assign any role. Everyone else may assign only
 * 'user' plus roles they hold themselves, so nobody grants a role above their own.
 */
export async function inviteUser(input: InviteUserInput) {
  const roleIds = input.roles?.length ? input.roles : ['user']

  const callerPermissions = await getPermissions(input.inviterId)
  if (!hasPermission(callerPermissions, PermissionId.USERS_UPDATE)) {
    const ownRoleIds = (await getRoles(input.inviterId)).map((r) => r.id)
    const grantable = new Set(['user', ...ownRoleIds])
    if (roleIds.some((r) => !grantable.has(r))) {
      return { rejected: 'roles-not-owned' as const }
    }
  }

  if (!(await roleIdsExist(roleIds))) return { rejected: 'invalid-roles' as const }

  let result
  try {
    result = await db
      .insert(users)
      .values({
        id: generateId(),
        firstName: input.firstName,
        lastName: input.lastName,
        email: input.email,
        picture: input.picture,
      })
      .returning()
  } catch (err) {
    if (isUniqueViolation(err)) return { rejected: 'email-taken' as const }
    throw err
  }

  const newUser = result[0]

  await db
    .insert(usersToRoles)
    .values(roleIds.map((roleId) => ({ userId: newUser.id, roleId })))

  await createInitialCollection(newUser.id)

  const userRoles = await getRoles(newUser.id)

  sendMail({
    to: newUser.email,
    template: 'invitation',
    data: { appUrl: signinUrl(newUser.email) },
    language: input.language,
  }).catch((err) => logger.error(err, 'Failed to send invitation email'))

  return { user: { ...newUser, roles: userRoles } }
}

export async function getUserDetail(id: string) {
  const [userRow] = await db
    .select({
      id: users.id,
      email: users.email,
      firstName: users.firstName,
      lastName: users.lastName,
      alias: users.alias,
      picture: users.picture,
      createdAt: users.createdAt,
    })
    .from(users)
    .where(eq(users.id, id))
    .limit(1)

  if (!userRow) return null

  const userRoles = await db
    .select({ id: roles.id, name: roles.name, description: roles.description })
    .from(usersToRoles)
    .innerJoin(roles, eq(usersToRoles.roleId, roles.id))
    .where(eq(usersToRoles.userId, id))

  const userPermissions = await db
    .selectDistinct({ id: permissions.id, name: permissions.name })
    .from(usersToRoles)
    .innerJoin(roleToPermissions, eq(usersToRoles.roleId, roleToPermissions.roleId))
    .innerJoin(permissions, eq(roleToPermissions.permissionId, permissions.id))
    .where(eq(usersToRoles.userId, id))

  const sessionRows = await db
    .select({ count: count() })
    .from(sessions)
    .where(eq(sessions.userId, id))

  return {
    ...userRow,
    roles: userRoles,
    permissions: userPermissions,
    sessionCount: sessionRows[0]?.count ?? 0,
  }
}

export interface AdminUserPatch {
  firstName?: string
  lastName?: string
  email?: string
  roles?: string[]
}

/** Field and role changes land in one transaction; removing the last admin throws. */
export async function updateUserAsAdmin(id: string, patch: AdminUserPatch) {
  if (!(await userExists(id))) return { rejected: 'not-found' as const }

  if (patch.roles && !(await roleIdsExist(patch.roles))) {
    return { rejected: 'invalid-roles' as const }
  }

  const newRoles = patch.roles
  await db.transaction(async (tx) => {
    await tx
      .update(users)
      .set({
        ...(patch.firstName !== undefined && { firstName: patch.firstName }),
        ...(patch.lastName !== undefined && { lastName: patch.lastName }),
        ...(patch.email !== undefined && { email: patch.email }),
      })
      .where(eq(users.id, id))

    if (!newRoles) return

    const currentRoles = await tx
      .select({ roleId: usersToRoles.roleId })
      .from(usersToRoles)
      .where(eq(usersToRoles.userId, id))

    const hadAdmin = currentRoles.some((r) => r.roleId === 'admin')
    if (hadAdmin && !newRoles.includes('admin')) {
      if ((await otherAdminCount(tx, id)) === 0) {
        throw new Error('Cannot remove the last admin')
      }
    }

    await tx.delete(usersToRoles).where(eq(usersToRoles.userId, id))
    if (newRoles.length > 0) {
      await tx
        .insert(usersToRoles)
        .values(newRoles.map((roleId) => ({ userId: id, roleId })))
    }
  })

  const [updated] = await db.select().from(users).where(eq(users.id, id)).limit(1)

  const updatedRoles = await db
    .select({ id: roles.id, name: roles.name })
    .from(usersToRoles)
    .innerJoin(roles, eq(usersToRoles.roleId, roles.id))
    .where(eq(usersToRoles.userId, id))

  return { user: { ...updated, roles: updatedRoles } }
}

export type DeleteUserResult = 'deleted' | 'not-found' | 'last-admin'

export async function deleteUser(id: string): Promise<DeleteUserResult> {
  if (!(await userExists(id))) return 'not-found'

  const [isAdmin] = await db
    .select({ count: count() })
    .from(usersToRoles)
    .where(and(eq(usersToRoles.userId, id), eq(usersToRoles.roleId, 'admin')))

  if (isAdmin.count > 0 && (await otherAdminCount(db, id)) === 0) {
    return 'last-admin'
  }

  await lucia.invalidateUserSessions(id)
  const handle = await getUserHandle(id)
  await db.transaction(async (tx) => {
    if (handle) await purgeHandle(tx, handle)
    await tx.delete(users).where(eq(users.id, id))
  })
  closeUserConnections(id)

  return 'deleted'
}

/** Signs the caller in as another user. Returns null when the target does not exist. */
export async function impersonateUser(callerId: string, targetId: string) {
  const [target] = await db
    .select({
      id: users.id,
      firstName: users.firstName,
      lastName: users.lastName,
      email: users.email,
      picture: users.picture,
    })
    .from(users)
    .where(eq(users.id, targetId))
    .limit(1)

  if (!target) return null

  const session = await lucia.createSession(target.id, {})
  logger.warn(
    {
      action: 'impersonate',
      callerId,
      targetId: target.id,
      sessionId: session.id,
    },
    `User ${callerId} impersonating ${target.id}`,
  )

  return { sessionId: session.id, user: target }
}
