import Elysia, { t } from 'elysia'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { usersToRoles } from '../../schema/users-roles.schema'
import { roles } from '../../schema/roles.schema'
import { sessions } from '../../schema/sessions.schema'
import { eq, sql, count, and, ne, inArray } from 'drizzle-orm'
import { permissions as permissionsSchema } from '../../schema/permissions.schema'
import { roleToPermissions } from '../../schema/roles-permissions.schema'
import { lucia } from '../../lucia'
import { generateId } from '../../lib/id'
import { hasPermission } from '../../services/auth/auth.service'
import { getRoles, getPermissions } from '../../services/auth/permissions.service'
import { sendMail } from '../../services/email/mailer.service'
import { clientOrigin } from '../../config/origins.config'

function signinUrl(email: string) {
  const url = new URL('/signin', clientOrigin)
  url.searchParams.set('email', email)
  return url.toString()
}
import { permissions, requireAuth } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import {
  updateUserAlias,
  isAliasAvailable,
  getUserHandle,
  updateUserKeys,
  KeysAlreadyRegistered,
  getUserIdentity,
  updateUserDisplayProfile,
} from '../../services/user/user.service'
import { emit } from '../../services/realtime/emit'
import { publish } from '../../services/realtime/event-bus.service'
import { resetUserIdentity } from '../../services/identity/identity-reset.service'
import { beginStepUp, verifyStepUp } from '../../services/auth/step-up.service'
import { type StepUpProof } from '../../types/step-up.types'
import { byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import { purgeHandle } from '../../services/identity/handle-references.service'
import { closeUserConnections } from '../../services/realtime/registry.service'
import {
  getUserKmVersion,
  commitRotation,
  RotationConflict,
  RotationIncomplete,
  RotationBlocked,
} from '../../services/identity/km-rotation.service'
import {
  getOrCreateUserPreferences,
  updateUserPreferences,
} from '../../services/user/user-preferences.service'
import { toPreferencesResponse } from '../../lib/user/user-preferences'
import { TRIP_MODE_TOKENS } from '../../types/departure-profile.types'
import { ASK_HISTORY_DAYS, type AskHistoryDays } from '../../types/ask-preferences.types'
import type { TLiteral } from '@sinclair/typebox'
import { SORT_PREFERENCES } from '../../types/trip.types'
import { createInitialCollection } from '../../services/library/collections.service'
import {
  listPendingRevocations,
  flushPendingRevocations,
  discardPendingRevocation,
} from '../../services/federation/revocations.service'
import { buildHandle, getServerDomain } from '../../services/federation/federation.service'
import { isValidAlias } from '../../lib/federation/handle'

import { billing } from '../../config'
import { logger } from '../../lib/logger'
import { getAdminUserSubscriptionInfo } from '../../services/billing/subscription.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { LANGUAGES } from '../../lib/i18n/i18n.types'

const app = new Elysia({ prefix: '/users' }).use(i18nPlugin)

// Admin routes — scoped inside a group so the permissions() middleware
// does not leak into the /me/* routes below.
app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_READ))
    .get(
      '/',
      async ({ query }) => {
        const page = Math.max(1, query.page ?? 1)
        const limit = Math.min(100, Math.max(1, query.limit ?? 25))
        const offset = (page - 1) * limit

        const [totalResult] = await db
          .select({ total: count() })
          .from(users)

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

        const usersWithSessionCounts = usersResult.map((user) => ({
          ...user,
          sessionCount: sessionCountMap.get(user.id) ?? 0,
        }))

        return {
          data: usersWithSessionCounts,
          total: totalResult.total,
          page,
          limit,
        }
      },
      {
        query: t.Object({
          page: t.Optional(t.Numeric({ minimum: 1 })),
          limit: t.Optional(t.Numeric({ minimum: 1, maximum: 100 })),
        }),
        detail: {
          tags: ['Users'],
        },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_CREATE))
    .post(
      '/',
      async ({ body, user, status, t, language }) => {
        const roleIds = body.roles?.length ? body.roles : ['user']

        // Assigning roles on invite is privileged. Callers with USERS_UPDATE
        // (the "role assignments" permission, e.g. admins) may assign any role.
        // Everyone else may only assign the default 'user' role plus roles they
        // themselves hold — so an alpha tester can invite other alpha testers,
        // but no one can grant a role above their own (no privilege escalation).
        const callerPermissions = await getPermissions(user.id)
        if (!hasPermission(callerPermissions, PermissionId.USERS_UPDATE)) {
          const ownRoleIds = (await getRoles(user.id)).map((r) => r.id)
          const grantable = new Set(['user', ...ownRoleIds])
          const disallowed = roleIds.filter((r) => !grantable.has(r))
          if (disallowed.length) {
            return status(403, {
              message: t('errors.user.inviteRolesNotOwned'),
            })
          }
        }

        // Validate roles exist
        const existingRoles = await db
          .select({ id: roles.id })
          .from(roles)
          .where(inArray(roles.id, roleIds))

        if (existingRoles.length !== roleIds.length) {
          return status(400, { message: t('errors.user.invalidRoleIds') })
        }

        let result
        try {
          result = await db
            .insert(users)
            .values({
              id: generateId(),
              firstName: body.firstName,
              lastName: body.lastName,
              email: body.email,
              picture: body.picture,
            })
            .returning()
        } catch (err: any) {
          // Postgres unique_violation = 23505 — a user with this email
          // already exists. Postgres.js surfaces it on .code; drizzle may
          // wrap it via .cause depending on the driver, so check both.
          const code = err?.code ?? err?.cause?.code
          if (code === '23505') {
            return status(409, {
              message: t('errors.user.emailAlreadyExists'),
            })
          }
          throw err
        }

        const newUser = result[0]

        await db.insert(usersToRoles).values(
          roleIds.map(roleId => ({ userId: newUser.id, roleId })),
        )

        await createInitialCollection(newUser.id)

        const userRoles = await getRoles(newUser.id)

        // The invitee has no account yet, so there is no saved preference to
        // read — the inviter's request language is the best signal available.
        sendMail({
          to: newUser.email,
          template: 'invitation',
          data: { appUrl: signinUrl(newUser.email) },
          language,
        }).catch(err => logger.error(err, 'Failed to send invitation email'))

        return {
          ...newUser,
          roles: userRoles,
        }
      },
      {
        body: t.Object({
          firstName: t.Optional(t.String()),
          lastName: t.Optional(t.String()),
          email: t.String({
            format: 'email',
          }),
          picture: t.Optional(t.String()),
          roles: t.Optional(t.Array(t.String())),
        }),
        detail: {
          tags: ['Users'],
          summary: 'Create a new user',
        },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_READ))
    .get(
      '/roles',
      async (_context) => {
        const result = await db.select().from(roles)
        return result
      },
      {
        detail: {
          tags: ['Users'],
        },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_READ))
    .get(
      '/roles/:id',
      async ({ params, status, t }) => {
        const [role] = await db
          .select()
          .from(roles)
          .where(eq(roles.id, params.id))
          .limit(1)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })

        const rolePerms = await db
          .select({
            id: permissionsSchema.id,
            name: permissionsSchema.name,
            isDefault: roleToPermissions.isDefault,
          })
          .from(roleToPermissions)
          .innerJoin(
            permissionsSchema,
            eq(roleToPermissions.permissionId, permissionsSchema.id),
          )
          .where(eq(roleToPermissions.roleId, params.id))

        const assignedUsers = await db
          .select({
            id: users.id,
            firstName: users.firstName,
            lastName: users.lastName,
            email: users.email,
            picture: users.picture,
          })
          .from(usersToRoles)
          .innerJoin(users, eq(usersToRoles.userId, users.id))
          .where(eq(usersToRoles.roleId, params.id))

        return {
          ...role,
          permissions: rolePerms,
          users: assignedUsers,
        }
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'] },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_CREATE))
    .post(
      '/roles',
      async ({ body, status, t }) => {
        const id = body.id || generateId()

        // Check for duplicate ID
        const [existing] = await db
          .select({ id: roles.id })
          .from(roles)
          .where(eq(roles.id, id))
          .limit(1)

        if (existing) {
          return status(409, { message: `A role with ID "${id}" already exists` })
        }

        if (body.permissions?.length) {
          const existingPerms = await db
            .select({ id: permissionsSchema.id })
            .from(permissionsSchema)
            .where(inArray(permissionsSchema.id, body.permissions))
          if (existingPerms.length !== body.permissions.length) {
            return status(400, { message: t('errors.user.invalidPermissionIds') })
          }
        }

        const [newRole] = await db
          .insert(roles)
          .values({
            id,
            name: body.name,
            description: body.description ?? '',
            isDefault: false,
          })
          .returning()

        if (body.permissions?.length) {
          await db.insert(roleToPermissions).values(
            body.permissions.map((permId) => ({
              roleId: id,
              permissionId: permId,
              isDefault: false,
            })),
          )
        }

        return newRole
      },
      {
        body: t.Object({
          id: t.Optional(t.String()),
          name: t.String(),
          description: t.Optional(t.String()),
          permissions: t.Optional(t.Array(t.String())),
        }),
        detail: { tags: ['Users'] },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_WRITE))
    .patch(
      '/roles/:id',
      async ({ params, body, status, t }) => {
        const [role] = await db
          .select()
          .from(roles)
          .where(eq(roles.id, params.id))
          .limit(1)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })
        if (role.isDefault) {
          return status(403, { message: t('errors.user.defaultRoleImmutable') })
        }

        const [updated] = await db
          .update(roles)
          .set({
            ...(body.name !== undefined && { name: body.name }),
            ...(body.description !== undefined && {
              description: body.description,
            }),
          })
          .where(eq(roles.id, params.id))
          .returning()

        return updated
      },
      {
        params: t.Object({ id: t.String() }),
        body: t.Object({
          name: t.Optional(t.String()),
          description: t.Optional(t.String()),
        }),
        detail: { tags: ['Users'] },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_DELETE))
    .delete(
      '/roles/:id',
      async ({ params, status, t }) => {
        const [role] = await db
          .select()
          .from(roles)
          .where(eq(roles.id, params.id))
          .limit(1)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })
        if (role.isDefault) {
          return status(403, { message: t('errors.user.defaultRoleUndeletable') })
        }

        // Unassign all users from this role, then delete
        await db
          .delete(usersToRoles)
          .where(eq(usersToRoles.roleId, params.id))
        await db
          .delete(roleToPermissions)
          .where(eq(roleToPermissions.roleId, params.id))
        await db.delete(roles).where(eq(roles.id, params.id))

        return status(204)
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'] },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_WRITE))
    .put(
      '/roles/:id/permissions',
      async ({ params, body, status, t }) => {
        const [role] = await db
          .select()
          .from(roles)
          .where(eq(roles.id, params.id))
          .limit(1)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })
        if (role.isDefault) {
          return status(403, { message: t('errors.user.defaultRolePermissionsImmutable') })
        }

        if (body.permissions.length > 0) {
          const existingPerms = await db
            .select({ id: permissionsSchema.id })
            .from(permissionsSchema)
            .where(inArray(permissionsSchema.id, body.permissions))
          if (existingPerms.length !== body.permissions.length) {
            return status(400, { message: t('errors.user.invalidPermissionIds') })
          }
        }

        await db
          .delete(roleToPermissions)
          .where(eq(roleToPermissions.roleId, params.id))

        if (body.permissions.length > 0) {
          await db.insert(roleToPermissions).values(
            body.permissions.map((permId) => ({
              roleId: params.id,
              permissionId: permId,
              isDefault: false,
            })),
          )
        }

        return { success: true }
      },
      {
        params: t.Object({ id: t.String() }),
        body: t.Object({
          permissions: t.Array(t.String()),
        }),
        detail: { tags: ['Users'] },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.PERMISSIONS_READ))
    .get(
      '/permissions',
      async (_context) => {
        const result = await db.select().from(permissionsSchema)
        return result
      },
      {
        detail: {
          tags: ['Users'],
          summary: 'Get all permissions',
        },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.PERMISSIONS_READ))
    .get(
      '/permissions/:id',
      async ({ params, status, t }) => {
        const [perm] = await db
          .select()
          .from(permissionsSchema)
          .where(eq(permissionsSchema.id, params.id))
          .limit(1)

        if (!perm) return status(404, { message: t('errors.user.permissionNotFound') })

        const associatedRoles = await db
          .select({
            id: roles.id,
            name: roles.name,
            description: roles.description,
            isDefault: roles.isDefault,
          })
          .from(roleToPermissions)
          .innerJoin(roles, eq(roleToPermissions.roleId, roles.id))
          .where(eq(roleToPermissions.permissionId, params.id))

        return {
          ...perm,
          roles: associatedRoles,
        }
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'] },
      },
    ),
)

// --- Single user CRUD ---
app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_READ))
    .get(
      '/:id',
      async ({ params, status, t }) => {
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
          .where(eq(users.id, params.id))
          .limit(1)

        if (!userRow) return status(404, { message: t('errors.notFound.user') })

        const userRoles = await db
          .select({ id: roles.id, name: roles.name, description: roles.description })
          .from(usersToRoles)
          .innerJoin(roles, eq(usersToRoles.roleId, roles.id))
          .where(eq(usersToRoles.userId, params.id))

        const userPermissions = await db
          .selectDistinct({ id: permissionsSchema.id, name: permissionsSchema.name })
          .from(usersToRoles)
          .innerJoin(roleToPermissions, eq(usersToRoles.roleId, roleToPermissions.roleId))
          .innerJoin(permissionsSchema, eq(roleToPermissions.permissionId, permissionsSchema.id))
          .where(eq(usersToRoles.userId, params.id))

        const sessionRows = await db
          .select({ count: count() })
          .from(sessions)
          .where(eq(sessions.userId, params.id))

        return {
          ...userRow,
          roles: userRoles,
          permissions: userPermissions,
          sessionCount: sessionRows[0]?.count ?? 0,
        }
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'] },
      },
    ),
)

// Separate billing endpoint so user detail loads instantly while billing
// data (which hits the Polar API) streams in independently.
app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_READ))
    .get(
      '/:id/billing',
      async ({ params, status, t }) => {
        if (!billing.enabled) {
          return status(404, { message: t('errors.subscription.billingNotEnabled') })
        }
        const billingInfo = await getAdminUserSubscriptionInfo(params.id)
        return billingInfo ?? { subscription: null, orders: [], portalUrl: null }
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'] },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_UPDATE))
    .patch(
      '/:id',
      async ({ params, body, status, t }) => {
        const [existing] = await db
          .select({ id: users.id })
          .from(users)
          .where(eq(users.id, params.id))
          .limit(1)

        if (!existing) return status(404, { message: t('errors.notFound.user') })

        // Validate roles upfront, before the transaction
        if (body.roles) {
          const existingRoles = await db
            .select({ id: roles.id })
            .from(roles)
            .where(inArray(roles.id, body.roles))

          if (existingRoles.length !== body.roles.length) {
            return status(400, { message: t('errors.user.invalidRoleIds') })
          }
        }

        // Atomic transaction: field updates + role changes together
        await db.transaction(async (tx) => {
          await tx
            .update(users)
            .set({
              ...(body.firstName !== undefined && { firstName: body.firstName }),
              ...(body.lastName !== undefined && { lastName: body.lastName }),
              ...(body.email !== undefined && { email: body.email }),
            })
            .where(eq(users.id, params.id))

          if (body.roles) {
            // Protect last admin: if removing admin role, verify another admin exists
            const currentRoles = await tx
              .select({ roleId: usersToRoles.roleId })
              .from(usersToRoles)
              .where(eq(usersToRoles.userId, params.id))

            const hadAdmin = currentRoles.some(r => r.roleId === 'admin')
            const willHaveAdmin = body.roles.includes('admin')

            if (hadAdmin && !willHaveAdmin) {
              const [adminCount] = await tx
                .select({ count: count() })
                .from(usersToRoles)
                .where(
                  and(
                    eq(usersToRoles.roleId, 'admin'),
                    ne(usersToRoles.userId, params.id),
                  ),
                )

              if (adminCount.count === 0) {
                throw new Error('Cannot remove the last admin')
              }
            }

            await tx.delete(usersToRoles).where(eq(usersToRoles.userId, params.id))
            if (body.roles.length > 0) {
              await tx.insert(usersToRoles).values(
                body.roles.map(roleId => ({ userId: params.id, roleId })),
              )
            }
          }
        })

        const [updated] = await db
          .select()
          .from(users)
          .where(eq(users.id, params.id))
          .limit(1)

        const updatedRoles = await db
          .select({ id: roles.id, name: roles.name })
          .from(usersToRoles)
          .innerJoin(roles, eq(usersToRoles.roleId, roles.id))
          .where(eq(usersToRoles.userId, params.id))

        return { ...updated, roles: updatedRoles }
      },
      {
        params: t.Object({ id: t.String() }),
        body: t.Object({
          firstName: t.Optional(t.String()),
          lastName: t.Optional(t.String()),
          email: t.Optional(t.String({ format: 'email' })),
          roles: t.Optional(t.Array(t.String())),
        }),
        detail: { tags: ['Users'] },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_DELETE))
    .delete(
      '/:id',
      async ({ params, user, status, t }) => {
        if (params.id === user.id) {
          return status(400, { message: t('errors.user.cannotDeleteSelf') })
        }

        const [existing] = await db
          .select({ id: users.id })
          .from(users)
          .where(eq(users.id, params.id))
          .limit(1)

        if (!existing) return status(404, { message: t('errors.notFound.user') })

        // Protect last admin
        const [isAdmin] = await db
          .select({ count: count() })
          .from(usersToRoles)
          .where(
            and(
              eq(usersToRoles.userId, params.id),
              eq(usersToRoles.roleId, 'admin'),
            ),
          )

        if (isAdmin.count > 0) {
          const [otherAdmins] = await db
            .select({ count: count() })
            .from(usersToRoles)
            .where(
              and(
                eq(usersToRoles.roleId, 'admin'),
                ne(usersToRoles.userId, params.id),
              ),
            )

          if (otherAdmins.count === 0) {
            return status(400, { message: t('errors.user.cannotDeleteLastAdmin') })
          }
        }

        await lucia.invalidateUserSessions(params.id)
        const handle = await getUserHandle(params.id)
        await db.transaction(async (tx) => {
          if (handle) await purgeHandle(tx, handle)
          await tx.delete(users).where(eq(users.id, params.id))
        })
        closeUserConnections(params.id)

        return status(204)
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'] },
      },
    ),
)

// --- Impersonation (dev only) ---
app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_UPDATE))
    .post(
      '/:id/impersonate',
      async ({ params, user, status, t }) => {
        if (process.env.NODE_ENV === 'production') {
          return status(403, { message: t('errors.user.impersonationNotAllowed') })
        }

        if (params.id === user.id) {
          return status(400, { message: t('errors.user.cannotImpersonateSelf') })
        }

        const [target] = await db
          .select({
            id: users.id,
            firstName: users.firstName,
            lastName: users.lastName,
            email: users.email,
            picture: users.picture,
          })
          .from(users)
          .where(eq(users.id, params.id))
          .limit(1)

        if (!target) return status(404, { message: t('errors.notFound.user') })

        const session = await lucia.createSession(target.id, {})
        logger.warn(
          {
            action: 'impersonate',
            callerId: user.id,
            targetId: target.id,
            sessionId: session.id,
          },
          `User ${user.id} impersonating ${target.id}`,
        )

        return {
          sessionId: session.id,
          user: target,
        }
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'] },
      },
    ),
)

/**
 * Reset the current user's encrypted data and federation identity.
 *
 * Last-resort escape hatch when the user has lost their recovery key
 * AND has no working passkey slot AND no other device to transfer
 * from. Wipes everything encrypted under the old seed (collections,
 * personal blobs, wrapped-master-key slots, device-wrap secrets,
 * friend relationships — because old signatures don't verify under
 * new keys) and nulls the federation identity columns so the user
 * can run a fresh setup on the next call to `PUT /users/me/keys`.
 *
 * Requires `confirm: 'erase-all-my-data'` in the body — a deliberate
 * speed-bump against accidental calls.
 */
const stepUpCookie = {
  httpOnly: true,
  secure: process.env.NODE_ENV === 'production',
  sameSite: 'lax',
  path: '/',
  maxAge: 5 * 60,
} as const

const stepUpRateLimit = rateLimitHandler(
  { name: 'identity-reset-step-up', limit: 10, windowMs: 15 * 60_000 },
  byUser,
)

app.use(requireAuth).post(
  '/me/identity/reset/step-up',
  async ({ user, body, cookie: { step_up_challenge }, language }) => {
    const challenge = await beginStepUp(user.id, {
      preferEmail: body?.method === 'email',
      language,
    })
    if (challenge.method === 'passkey') {
      step_up_challenge.set({
        value: challenge.options.challenge,
        ...stepUpCookie,
      })
    }
    return challenge
  },
  {
    beforeHandle: stepUpRateLimit,
    body: t.Optional(
      t.Object({ method: t.Optional(t.Literal('email')) }),
    ),
    detail: {
      tags: ['Users', 'Federation'],
      description:
        'Start the re-authentication an identity reset requires. Returns ' +
        'passkey assertion options when the user has a passkey, otherwise ' +
        'emails a one-time code. Pass `method: "email"` to force the code. ' +
        'Shares a limit of 10 a user every 15 minutes with the reset itself.',
    },
  },
)

app.use(requireAuth).post(
  '/me/identity/reset',
  async ({ user, body, status, t, cookie: { step_up_challenge } }) => {
    if (body.confirm !== 'erase-all-my-data') {
      return status(400, {
        message: t('errors.user.eraseConfirmationRequired'),
      })
    }
    const expected =
      typeof step_up_challenge.value === 'string'
        ? step_up_challenge.value
        : undefined
    step_up_challenge.remove()
    const verified = await verifyStepUp(
      user.id,
      { passkey: body.passkey as StepUpProof['passkey'], code: body.code },
      expected,
    )
    if (!verified) {
      return status(401, { message: t('errors.user.stepUpFailed') })
    }
    await resetUserIdentity(user.id)
    return { success: true }
  },
  {
    beforeHandle: stepUpRateLimit,
    body: t.Object({
      confirm: t.Literal('erase-all-my-data'),
      code: t.Optional(t.String({ maxLength: 16 })),
      passkey: t.Optional(t.Any()),
    }),
    detail: {
      tags: ['Users', 'Federation'],
      description:
        "Last-resort: wipe all of this user's encrypted data and clear " +
        'the federation identity so they can re-run identity setup. ' +
        'Requires a fresh step-up from `/me/identity/reset/step-up`: the ' +
        'passkey assertion as `passkey`, or the emailed code as `code`. ' +
        'Session + passkeys survive; everything encrypted under the old ' +
        'seed is gone. Irreversible.',
    },
  },
)

/**
 * List peer handles that need a RELATIONSHIP_REVOKE sent to them after
 * an identity reset. Populated at reset time by `resetUserIdentity`;
 * drained by the client once new keys are registered (see
 * `/me/revocations/flush`). The list is empty in the normal case.
 */
app.use(requireAuth).get(
  '/me/revocations/pending',
  async ({ user }) => {
    const rows = await listPendingRevocations(user.id)
    return { revocations: rows }
  },
  {
    detail: {
      tags: ['Users', 'Federation'],
      description:
        'List peer handles queued for revocation after an identity reset.',
    },
  },
)

/**
 * Forward a batch of client-signed RELATIONSHIP_REVOKE messages to the
 * matching peers and delete the `pending_revocations` rows for any that
 * deliver successfully. Each item carries the v2 envelope signature,
 * nonce, and timestamp the client produced; the server does not
 * synthesize any of those fields.
 */
app.use(requireAuth).post(
  '/me/revocations/flush',
  async ({ user, body }) => {
    const results = await flushPendingRevocations(user.id, body.items)
    return { results }
  },
  {
    body: t.Object({
      items: t.Array(
        t.Object({
          peerHandle: t.String(),
          signature: t.String(),
          nonce: t.String(),
          timestamp: t.String(),
          messageVersion: t.Optional(t.Number()),
        }),
      ),
    }),
    detail: {
      tags: ['Users', 'Federation'],
      description:
        'Deliver client-signed RELATIONSHIP_REVOKE envelopes to their ' +
        'peers. Rows that deliver are dropped; failures stay queued for ' +
        'retry.',
    },
  },
)

/**
 * Drop a pending revocation without sending. Used when a peer handle
 * is known to be unreachable (the client has already decided the row
 * is permanently orphaned and doesn't want to keep retrying).
 */
app.use(requireAuth).delete(
  '/me/revocations/pending/:peerHandle',
  async ({ user, params: { peerHandle }, status, t }) => {
    const decoded = decodeURIComponent(peerHandle)
    const deleted = await discardPendingRevocation(user.id, decoded)
    if (!deleted) return status(404, { message: t('errors.user.noPendingRevocation') })
    return { success: true }
  },
  {
    params: t.Object({ peerHandle: t.String() }),
    detail: {
      tags: ['Users', 'Federation'],
      description: 'Drop a queued revocation without delivering it.',
    },
  },
)

/**
 * Get current user's federation identity
 */
app.use(requireAuth).get(
  '/me/identity',
  async ({ user, status, t }) => {
    const identity = await getUserIdentity(user.id)
    if (!identity) {
      return status(404, { message: t('errors.notFound.user') })
    }
    return {
      ...identity,
      domain: getServerDomain(),
    }
  },
  {
    detail: {
      tags: ['Users', 'Federation'],
      description:
        'Get current user federation identity (handle, keys, and the ' +
        'master-key version those keys belong to)',
    },
  },
)

/**
 * Update current user's alias
 */
app.use(requireAuth).patch(
  '/me/alias',
  async ({ user, body, status, t }) => {
    const { alias } = body

    if (!isValidAlias(alias)) {
      return status(400, {
        message: t('errors.user.invalidAlias'),
      })
    }

    const result = await updateUserAlias(user.id, alias)

    if (!result.success) {
      return status(400, { message: result.error || 'Failed to update alias' })
    }

    return {
      alias,
      handle: buildHandle(alias),
    }
  },
  {
    body: t.Object({
      alias: t.String(),
    }),
    detail: {
      tags: ['Users', 'Federation'],
      description: 'Update current user alias (username for federation)',
    },
  },
)

/**
 * Check alias availability
 */
app.use(requireAuth).get(
  '/alias/check',
  async ({ user, query }) => {
    const { alias } = query

    if (!isValidAlias(alias)) {
      return { available: false }
    }

    return { available: await isAliasAvailable(alias, user.id) }
  },
  {
    query: t.Object({
      alias: t.String(),
    }),
    detail: {
      tags: ['Users', 'Federation'],
      description: 'Check if an alias is available',
    },
  },
)

/**
 * Register or update public keys
 */
app.use(requireAuth).put(
  '/me/keys',
  async ({ user, body, status }) => {
    const { signingKey, encryptionKey } = body
    try {
      await updateUserKeys(user.id, signingKey, encryptionKey)
    } catch (err) {
      if (err instanceof KeysAlreadyRegistered) {
        return status(409, { message: err.message })
      }
      throw err
    }
    return { success: true }
  },
  {
    body: t.Object({
      signingKey: t.String(),
      encryptionKey: t.String(),
    }),
    detail: {
      tags: ['Users', 'Federation'],
      description:
        'Register federation public keys. Succeeds when the account has none ' +
        'yet or already holds exactly these; 409 when different keys are ' +
        'registered (those change only via rotation commit or identity reset).',
    },
  },
)

/**
 * Update current user's display profile (cleartext first/last name).
 */
app.use(requireAuth).patch(
  '/me/profile',
  async ({ user, body, set }) => {
    await updateUserDisplayProfile(user.id, {
      firstName: body.firstName ?? undefined,
      lastName: body.lastName ?? undefined,
      picture: body.picture ?? undefined,
    })
    set.status = 200
    return { success: true }
  },
  {
    body: t.Object({
      firstName: t.Optional(t.Union([t.String(), t.Null()])),
      lastName: t.Optional(t.Union([t.String(), t.Null()])),
      picture: t.Optional(t.Union([t.String(), t.Null()])),
    }),
    detail: {
      tags: ['Users'],
      description: 'Update current user display profile (first/last name)',
    },
  },
)

/**
 * Read the current master-key version. Clients compare this against the
 * kmVersion on any record they're reading to detect a rotation in progress.
 */
app.use(requireAuth).get(
  '/me/km-version',
  async ({ user, status, t }) => {
    const v = await getUserKmVersion(user.id)
    if (v === null) return status(404, { message: t('errors.notFound.user') })
    return { kmVersion: v }
  },
  {
    detail: {
      tags: ['Users', 'KmRotation'],
      description: 'Get current master-key version (Part C.7)',
    },
  },
)

/**
 * Atomic rotation commit. Caller sends the full post-rotation state —
 * new public keys, re-encrypted personal blobs, re-encrypted collection
 * envelopes, re-sealed wrapped-master-key slots — along with
 * `expectedCurrent` (their view of kmVersion). The server applies it
 * all inside one DB transaction gated by a CAS check: if another device
 * rotated first, we reject with 409 and NOTHING is written, leaving
 * the winning device's state intact.
 *
 * This is the correctness fix for the previous race where client-side
 * rotation did sequential PUTs (PUT keys → PUT each blob → POST each
 * slot → CAS advance). If the CAS failed after those PUTs, the server
 * already had the loser's public keys and mixed data.
 */
const rotationRecord = t.Object({
  id: t.String(),
  metadataEncrypted: t.Optional(t.String()),
  bodyEncrypted: t.Optional(t.String()),
})
const rotationEnvelope = t.Object({
  id: t.String(),
  encryptedData: t.String(),
  nonce: t.String(),
})

app.use(requireAuth).post(
  '/me/km-version/commit',
  async ({ user, body, status }) => {
    try {
      const nextKmVersion = await commitRotation({
        userId: user.id,
        expectedCurrent: body.expectedCurrent,
        signingKey: body.signingKey,
        encryptionKey: body.encryptionKey,
        blobs: body.blobs,
        collections: body.collections,
        routes: body.routes,
        canvases: body.canvases,
        trips: body.trips,
        shares: body.shares,
        incomingShares: body.incomingShares,
        friendPins: body.friendPins,
        slots: body.slots,
        recoveryKeyConfirmed: body.recoveryKeyConfirmed,
      })
      return { kmVersion: nextKmVersion }
    } catch (err) {
      if (err instanceof RotationConflict) {
        return status(409, { message: err.message })
      }
      if (err instanceof RotationIncomplete) {
        return status(422, { message: err.message, missing: err.missing })
      }
      if (err instanceof RotationBlocked) {
        return status(422, { message: err.message })
      }
      throw err
    }
  },
  {
    body: t.Object({
      expectedCurrent: t.Number(),
      signingKey: t.String(),
      encryptionKey: t.String(),
      blobs: t.Optional(
        t.Array(
          t.Object({
            blobType: t.String(),
            encryptedBlob: t.String(),
          }),
        ),
      ),
      collections: t.Optional(
        t.Array(
          t.Object({
            id: t.String(),
            metadataEncrypted: t.Optional(t.String()),
            points: t.Optional(
              t.Array(t.Object({ id: t.String(), encryptedData: t.String() })),
            ),
          }),
        ),
      ),
      routes: t.Optional(t.Array(rotationRecord)),
      canvases: t.Optional(t.Array(rotationRecord)),
      trips: t.Optional(t.Array(rotationRecord)),
      shares: t.Optional(t.Array(rotationEnvelope)),
      incomingShares: t.Optional(t.Array(rotationEnvelope)),
      friendPins: t.Optional(
        t.Array(
          t.Object({
            friendHandle: t.String(),
            encryptedPin: t.String(),
            nonce: t.String(),
          }),
        ),
      ),
      slots: t.Optional(
        t.Array(
          t.Object({
            credentialId: t.String(),
            wrappedKm: t.String(),
            wrapAlgo: t.Optional(t.String()),
            slotSignature: t.String(),
          }),
        ),
      ),
      recoveryKeyConfirmed: t.Optional(t.Boolean()),
    }),
    detail: {
      tags: ['Users', 'KmRotation'],
      description:
        'Atomic rotation commit. Applies new public keys and every record ' +
        're-encrypted under the new seed (blobs, collections and points, ' +
        'routes, canvases, saved trips, share envelopes both ways, friend pins, passkey ' +
        'slots) in one transaction gated by a CAS on kmVersion. Slots not ' +
        're-sealed are deleted. 409 when another device rotated first; 422 ' +
        'when a seed-derived record is missing, a private collection is ' +
        'shared with another server, or neither a slot nor a confirmed ' +
        'recovery key would unlock the new keys. Nothing is written on error.',
    },
  },
)

/** Client-owned settings are opaque here; a key cap keeps one account from storing arbitrary bulk. */
const MAX_PREFERENCE_KEYS = 64
const PreferenceBlob = t.Record(t.String(), t.Unknown(), { maxProperties: MAX_PREFERENCE_KEYS })
const clientSettings = (description: string) =>
  t.Object({}, { additionalProperties: true, maxProperties: MAX_PREFERENCE_KEYS, description })

const NavigationPreferencesSchema = t.Object(
  {
    excludedModes: t.Array(
      t.UnionEnum(TRIP_MODE_TOKENS),
      { uniqueItems: true, description: 'Modes left out of trip planning. Walking is always allowed.' },
    ),
    sortPreference: t.Nullable(t.UnionEnum(SORT_PREFERENCES), {
      description: 'Default trip ranking; null is balanced.',
    }),
    routing: t.Object(
      { general: PreferenceBlob, mode: t.Record(t.String(), PreferenceBlob, { maxProperties: MAX_PREFERENCE_KEYS }) },
      { description: `Routing preferences: keys shared by every mode, plus per-mode slices; at most ${MAX_PREFERENCE_KEYS} keys each.` },
    ),
    speech: clientSettings(`Voice guidance speech settings, at most ${MAX_PREFERENCE_KEYS} keys.`),
    guidance: clientSettings(`Turn-by-turn guidance settings, at most ${MAX_PREFERENCE_KEYS} keys.`),
  },
  { additionalProperties: false },
)

const AskPreferencesSchema = t.Object(
  {
    enabled: t.Boolean({ description: 'Off hides Ask everywhere and refuses /ask and /mcp.' }),
    suggest: t.Boolean({ description: 'Select Ask first when a search reads like a question.' }),
    shareLocation: t.Boolean({ description: 'Send where the user is and their Home and Work with each question.' }),
    webSearch: t.Boolean({ description: 'Let Ask search the web.' }),
    saveHistory: t.Boolean({ description: 'Keep Ask threads, end-to-end encrypted, on the account.' }),
    keepDays: t.Union(ASK_HISTORY_DAYS.map((days) => t.Literal(days)) as unknown as [TLiteral<AskHistoryDays>], {
      description: 'Days a thread is kept after it was last used; 0 keeps it until deleted.',
    }),
  },
  { additionalProperties: false },
)

const AppPreferencesSchema = t.Partial(
  t.Object(
    {
      theme: clientSettings('Accent color, corner radius and light or dark mode.'),
      map: clientSettings('Map look and behavior that suits any device: basemap, labels, projection, snapping.'),
      general: clientSettings('Floor numbering and where the home sheet opens.'),
      layerAppearances: clientSettings('The look chosen for each built-in layer, by layer id.'),
      security: clientSettings('The signing key whose recovery words the user has confirmed they saved, and when to next remind them if not.'),
    },
    { additionalProperties: false },
  ),
)

const UserPreferencesSchema = t.Object({
  language: t.String(),
  unitSystem: t.String(),
  navigation: t.Partial(NavigationPreferencesSchema),
  ask: AskPreferencesSchema,
  app: AppPreferencesSchema,
})

/**
 * Get current user's preferences
 */
app.use(requireAuth).get(
  '/me/preferences',
  async ({ user }) => toPreferencesResponse(await getOrCreateUserPreferences(user.id)),
  {
    response: UserPreferencesSchema,
    detail: {
      tags: ['Users'],
      description:
        'Get current user preferences: language, unit system, navigation, Ask and app. ' +
        'Each navigation section (excludedModes, sortPreference, routing, speech, ' +
        'guidance) and app section (theme, map, general, layerAppearances, security) is ' +
        'absent until first saved.',
    },
  },
)

/**
 * Update current user's preferences
 */
app.use(requireAuth).put(
  '/me/preferences',
  async ({ user, body }) => {
    const updates: Parameters<typeof updateUserPreferences>[1] = {}
    if (body.language !== undefined) updates.language = body.language
    if (body.unitSystem !== undefined) updates.unitSystem = body.unitSystem
    if (body.navigation !== undefined) updates.navigation = body.navigation
    if (body.ask !== undefined) updates.ask = body.ask
    if (body.app !== undefined) updates.app = body.app
    if (!Object.keys(updates).length) return toPreferencesResponse(await getOrCreateUserPreferences(user.id))
    const response = toPreferencesResponse(await updateUserPreferences(user.id, updates))
    publish('preferences:updated', { ...response, origin: body.origin }, { localUserIds: [user.id], remoteHandles: [] })
    return response
  },
  {
    body: t.Object({
      language: t.Optional(t.Union(LANGUAGES.map((language) => t.Literal(language)))),
      unitSystem: t.Optional(
        t.Union([t.Literal('metric'), t.Literal('imperial')]),
      ),
      navigation: t.Optional(t.Partial(NavigationPreferencesSchema)),
      ask: t.Optional(t.Partial(AskPreferencesSchema)),
      app: t.Optional(AppPreferencesSchema),
      origin: t.Optional(t.String({
        maxLength: 64,
        description: "The sending client's id, echoed in the preferences:updated event so it can skip its own change.",
      })),
    }),
    response: UserPreferencesSchema,
    detail: {
      tags: ['Users'],
      description:
        'Update current user preferences. Each navigation or app section sent ' +
        'replaces the stored one; sections left out are kept. Ask settings ' +
        'sent are merged into the stored ones. A change is pushed to the ' +
        "user's other signed-in clients as a preferences:updated event.",
    },
  },
)

/**
 * Mark onboarding complete for the current user
 */
app.use(requireAuth).post(
  '/me/onboarding/complete',
  async ({ user }) => {
    const now = new Date()
    await db
      .update(users)
      .set({ onboardingCompletedAt: now })
      .where(eq(users.id, user.id))

    await emit.userProfile(
      'user:profile-updated',
      { id: user.id, onboardingCompletedAt: now.toISOString() },
      user.id,
    )

    return { onboardingCompletedAt: now.toISOString() }
  },
  {
    detail: {
      tags: ['Users'],
      description: 'Mark onboarding as complete for the current user',
    },
  },
)

export default app
