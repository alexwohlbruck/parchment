import Elysia, { t, status } from 'elysia'
import {
  clearRolePermissions,
  deleteRole,
  findPermission,
  findRole,
  grantRolePermissions,
  insertRole,
  listPermissionRoles,
  listPermissions,
  listRolePermissions,
  listRoleUsers,
  listRoles,
  permissionIdsExist,
  roleIdTaken,
  updateRole,
} from '../../services/user/role.service'
import {
  getUserDetail,
  impersonateUser,
  inviteUser,
  listUsersPage,
  updateUserAsAdmin,
} from '../../services/user/user-admin.service'
import { completeOnboarding } from '../../services/user/onboarding.service'
import { deleteAccount } from '../../services/user/account-deletion.service'
import { savePreferences } from '../../services/user/preferences-sync.service'
import { generateId } from '../../lib/id'
import { permissions, requireAuth } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import {
  updateUserAlias,
  isAliasAvailable,
  updateUserKeys,
  KeysAlreadyRegistered,
  getUserIdentity,
  updateUserDisplayProfile,
} from '../../services/user/user.service'
import { resetUserIdentity } from '../../services/identity/identity-reset.service'
import { beginStepUp, verifyStepUp } from '../../services/auth/step-up.service'
import { type StepUpProof } from '../../types/step-up.types'
import { byUser, rateLimitHandler } from '../../middleware/rate-limit.middleware'
import {
  getUserKmVersion,
  commitRotation,
  RotationConflict,
  RotationIncomplete,
  RotationBlocked,
} from '../../services/identity/km-rotation.service'
import { getOrCreateUserPreferences } from '../../services/user/user-preferences.service'
import { toPreferencesResponse } from '../../lib/user/user-preferences'
import { TRIP_MODE_TOKENS } from '../../types/departure-profile.types'
import { ASK_HISTORY_DAYS, type AskHistoryDays } from '../../types/ask-preferences.types'
import type { TLiteral } from '@sinclair/typebox'
import { SORT_PREFERENCES } from '../../types/trip.types'
import {
  listPendingRevocations,
  flushPendingRevocations,
  discardPendingRevocation,
} from '../../services/federation/revocations.service'
import { buildHandle, getServerDomain } from '../../services/federation/federation.service'
import { isValidAlias } from '../../lib/federation/handle'

import { billing } from '../../config'
import { getAdminUserSubscriptionInfo } from '../../services/billing/subscription.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { LANGUAGES, type Language } from '../../lib/i18n/i18n.types'
import { PasskeyAssertionSchema } from '../../types/webauthn-api.types'
import { NO_CONTENT } from '../../types/api-response.types'
import {
  aliasAvailabilitySchema,
  aliasSchema,
  identitySchema,
  impersonationSchema,
  jsonResponse,
  kmVersionSchema,
  onboardingSchema,
  pendingRevocationsSchema,
  permissionDetailSchema,
  permissionSchema,
  revocationFlushSchema,
  roleDetailSchema,
  roleSchema,
  stepUpChallengeSchema,
  userBillingSchema,
  userDetailSchema,
  userPageSchema,
} from './user.schemas'
import { toAdminUser } from '../../lib/user/admin-user'

const adminUserSchema = t.Object({
  id: t.String(),
  email: t.String(),
  firstName: t.Nullable(t.String()),
  lastName: t.Nullable(t.String()),
  alias: t.Nullable(t.String()),
  picture: t.Nullable(t.String()),
  createdAt: t.Nullable(t.Date()),
  onboardingCompletedAt: t.Nullable(t.Date()),
  roles: t.Array(t.Object({ id: t.String(), name: t.String() })),
})
const errorSchema = t.Object({ message: t.String() })

const app = new Elysia({ prefix: '/users' }).use(i18nPlugin)

const IMPERSONATION_ENVS = ['development', 'test']

// Admin routes — scoped inside a group so the permissions() middleware
// does not leak into the /me/* routes below.
app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_READ))
    .get(
      '/',
      async ({ query }) => listUsersPage(query),
      {
        query: t.Object({
          page: t.Optional(t.Numeric({ minimum: 1 })),
          limit: t.Optional(t.Numeric({ minimum: 1, maximum: 100 })),
        }),
        detail: {
          tags: ['Users'],
          responses: { 200: jsonResponse(userPageSchema, 'One page of users') },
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
        const result = await inviteUser({ ...body, inviterId: user.id, language })
        if (result.rejected === 'roles-not-owned') {
          return status(403, { message: t('errors.user.inviteRolesNotOwned') })
        }
        if (result.rejected === 'invalid-roles') {
          return status(400, { message: t('errors.user.invalidRoleIds') })
        }
        if (result.rejected === 'email-taken') {
          return status(409, { message: t('errors.user.emailAlreadyExists') })
        }

        return toAdminUser(result.user)
      },
      {
        response: { 200: adminUserSchema, 400: errorSchema, 403: errorSchema, 409: errorSchema },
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
        return listRoles()
      },
      {
        detail: {
          tags: ['Users'],
          responses: { 200: jsonResponse(t.Array(roleSchema), 'Every role') },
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
        const role = await findRole(params.id)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })

        const rolePerms = await listRolePermissions(params.id)
        const assignedUsers = await listRoleUsers(params.id)

        return {
          ...role,
          permissions: rolePerms,
          users: assignedUsers,
        }
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'], responses: { 200: jsonResponse(roleDetailSchema, 'The role, its permissions and its users') } },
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

        if (await roleIdTaken(id)) {
          return status(409, { message: `A role with ID "${id}" already exists` })
        }

        if (body.permissions?.length && !(await permissionIdsExist(body.permissions))) {
          return status(400, { message: t('errors.user.invalidPermissionIds') })
        }

        const newRole = await insertRole({ id, name: body.name, description: body.description })

        if (body.permissions?.length) {
          await grantRolePermissions(id, body.permissions)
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
        detail: { tags: ['Users'], responses: { 200: jsonResponse(roleSchema, 'The new role') } },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_WRITE))
    .patch(
      '/roles/:id',
      async ({ params, body, status, t }) => {
        const role = await findRole(params.id)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })
        if (role.isDefault) {
          return status(403, { message: t('errors.user.defaultRoleImmutable') })
        }

        return updateRole(params.id, body)
      },
      {
        params: t.Object({ id: t.String() }),
        body: t.Object({
          name: t.Optional(t.String()),
          description: t.Optional(t.String()),
        }),
        detail: { tags: ['Users'], responses: { 200: jsonResponse(roleSchema, 'The updated role') } },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_DELETE))
    .delete(
      '/roles/:id',
      async ({ params, status, t }) => {
        const role = await findRole(params.id)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })
        if (role.isDefault) {
          return status(403, { message: t('errors.user.defaultRoleUndeletable') })
        }

        await deleteRole(params.id)

        return status(204)
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'], responses: { 204: NO_CONTENT } },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.ROLES_WRITE))
    .put(
      '/roles/:id/permissions',
      async ({ params, body, status, t }) => {
        const role = await findRole(params.id)

        if (!role) return status(404, { message: t('errors.user.roleNotFound') })
        if (role.isDefault) {
          return status(403, { message: t('errors.user.defaultRolePermissionsImmutable') })
        }

        if (body.permissions.length > 0 && !(await permissionIdsExist(body.permissions))) {
          return status(400, { message: t('errors.user.invalidPermissionIds') })
        }

        await clearRolePermissions(params.id)

        if (body.permissions.length > 0) {
          await grantRolePermissions(params.id, body.permissions)
        }

        return status(204)
      },
      {
        params: t.Object({ id: t.String() }),
        body: t.Object({
          permissions: t.Array(t.String()),
        }),
        detail: { tags: ['Users'], responses: { 204: NO_CONTENT } },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.PERMISSIONS_READ))
    .get(
      '/permissions',
      async (_context) => {
        return listPermissions()
      },
      {
        detail: {
          tags: ['Users'],
          summary: 'Get all permissions',
          responses: { 200: jsonResponse(t.Array(permissionSchema), 'Every permission') },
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
        const perm = await findPermission(params.id)

        if (!perm) return status(404, { message: t('errors.user.permissionNotFound') })

        const associatedRoles = await listPermissionRoles(params.id)

        return {
          ...perm,
          roles: associatedRoles,
        }
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'], responses: { 200: jsonResponse(permissionDetailSchema, 'The permission and the roles that grant it') } },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_READ))
    .get(
      '/:id',
      async ({ params, status, t }) => {
        const detail = await getUserDetail(params.id)
        if (!detail) return status(404, { message: t('errors.notFound.user') })
        return detail
      },
      {
        params: t.Object({ id: t.String() }),
        detail: { tags: ['Users'], responses: { 200: jsonResponse(userDetailSchema, 'The user, their roles, permissions and session count') } },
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
        detail: { tags: ['Users'], responses: { 200: jsonResponse(userBillingSchema, "The user's Polar customer, subscription and orders") } },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_UPDATE))
    .patch(
      '/:id',
      async ({ params, body, status, t }) => {
        const result = await updateUserAsAdmin(params.id, body)
        if (result.rejected === 'not-found') {
          return status(404, { message: t('errors.notFound.user') })
        }
        if (result.rejected === 'invalid-roles') {
          return status(400, { message: t('errors.user.invalidRoleIds') })
        }
        if (result.rejected === 'last-admin') {
          return status(400, { message: t('errors.user.cannotRemoveLastAdmin') })
        }

        return toAdminUser(result.user)
      },
      {
        response: { 200: adminUserSchema, 400: errorSchema, 404: errorSchema },
        params: t.Object({ id: t.String() }),
        body: t.Object({
          firstName: t.Optional(t.String()),
          lastName: t.Optional(t.String()),
          email: t.Optional(t.String({ format: 'email' })),
          roles: t.Optional(t.Array(t.String())),
        }),
        detail: {
          tags: ['Users'],
          summary: 'Update a user',
          description:
            'Replaces the user\'s roles when `roles` is sent. Returns 400 without changing anything if it would leave no admin.',
        },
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

        const result = await deleteAccount(params.id)
        if (result === 'not-found') {
          return status(404, { message: t('errors.notFound.user') })
        }
        if (result === 'last-admin') {
          return status(400, { message: t('errors.user.cannotDeleteLastAdmin') })
        }

        return status(204)
      },
      {
        params: t.Object({ id: t.String() }),
        detail: {
          tags: ['Users'],
          summary: 'Delete a user',
          description: 'Ends their sessions too. Returns 400 for yourself or the last admin.',
          responses: { 204: NO_CONTENT },
        },
      },
    ),
)

app.group('', (admin) =>
  admin
    .use(permissions(PermissionId.USERS_UPDATE))
    .post(
      '/:id/impersonate',
      async ({ params, user, status, t }) => {
        if (!IMPERSONATION_ENVS.includes(process.env.NODE_ENV ?? '')) {
          return status(403, { message: t('errors.user.impersonationNotAllowed') })
        }

        if (params.id === user.id) {
          return status(400, { message: t('errors.user.cannotImpersonateSelf') })
        }

        const impersonation = await impersonateUser(user.id, params.id)
        if (!impersonation) return status(404, { message: t('errors.notFound.user') })

        return impersonation
      },
      {
        params: t.Object({ id: t.String() }),
        detail: {
          tags: ['Users'],
          description: 'Sign in as another user. Only available when the server runs with `NODE_ENV` set to `development`.',
          responses: { 200: jsonResponse(impersonationSchema, 'A session signed in as the user') },
        },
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

const stepUpRoute = {
  beforeHandle: stepUpRateLimit,
  body: t.Optional(t.Object({ method: t.Optional(t.Literal('email')) })),
} as const

const stepUpDescription =
  'Returns passkey assertion options when the user has a passkey, otherwise emails a one-time code. ' +
  'Pass `method: "email"` to force the code. Shares a limit of 10 a user every 15 minutes with the ' +
  'actions it unlocks.'

async function startStepUp(
  userId: string,
  method: 'email' | undefined,
  language: Language,
  challengeCookie: { set(options: typeof stepUpCookie & { value: string }): unknown },
) {
  const challenge = await beginStepUp(userId, { preferEmail: method === 'email', language })
  if (challenge.method === 'passkey') {
    challengeCookie.set({ value: challenge.options.challenge, ...stepUpCookie })
  }
  return challenge
}

const stepUpHandler = ({
  user,
  body,
  cookie: { step_up_challenge },
  language,
}: {
  user: { id: string }
  body?: { method?: 'email' } | null
  cookie: Record<string, { set(options: typeof stepUpCookie & { value: string }): unknown }>
  language: Language
}) => startStepUp(user.id, body?.method, language, step_up_challenge)

/** Consumes the pending step-up challenge and checks the proof against it. */
function confirmStepUp(
  userId: string,
  proof: { passkey?: unknown; code?: string },
  challengeCookie: { value: unknown; remove(): void },
) {
  const expected = typeof challengeCookie.value === 'string' ? challengeCookie.value : undefined
  challengeCookie.remove()
  return verifyStepUp(userId, { passkey: proof.passkey as StepUpProof['passkey'], code: proof.code }, expected)
}

app.use(requireAuth).post('/me/identity/reset/step-up', stepUpHandler, {
  ...stepUpRoute,
  detail: {
    tags: ['Users', 'Federation'],
    description: `Start the re-authentication an identity reset requires. ${stepUpDescription}`,
    responses: { 200: jsonResponse(stepUpChallengeSchema, 'How to prove it is the user') },
  },
})

app.use(requireAuth).post('/me/delete/step-up', stepUpHandler, {
  ...stepUpRoute,
  detail: {
    tags: ['Users'],
    description: `Start the re-authentication deleting the account requires. ${stepUpDescription}`,
    responses: { 200: jsonResponse(stepUpChallengeSchema, 'How to prove it is the user') },
  },
})

app.use(requireAuth).delete(
  '/me',
  async ({ user, body, status, t, cookie: { step_up_challenge } }) => {
    if (!(await confirmStepUp(user.id, body, step_up_challenge))) {
      return status(403, { message: t('errors.user.stepUpFailed') })
    }
    const result = await deleteAccount(user.id)
    if (result === 'last-admin') {
      return status(409, { message: t('errors.user.lastAdminCannotLeave') })
    }
    return status(204)
  },
  {
    beforeHandle: stepUpRateLimit,
    body: t.Object({
      confirm: t.Literal('delete-my-account'),
      code: t.Optional(t.String({ maxLength: 16 })),
      passkey: t.Optional(PasskeyAssertionSchema),
    }),
    detail: {
      tags: ['Users'],
      summary: 'Delete my account',
      description:
        'Deletes the signed-in user and everything they own, immediately and for good: sessions, devices and ' +
        'push tokens, keys and encrypted data, library, trips, location sharing, friends, shares, blocks, ' +
        'integrations and preferences. Collections they shared disappear from recipients\' lists on this server. ' +
        'Afterwards the avatar file is deleted, the OpenStreetMap token revoked and the billing customer removed. ' +
        'Reports they filed are kept without their name. Requires a fresh step-up from `/me/delete/step-up`: ' +
        'the passkey assertion as `passkey`, or the emailed code as `code`. 403 when the proof fails, so the session ' +
        'stays; 409 when they are the only admin.',
      responses: { 204: NO_CONTENT },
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
    if (!(await confirmStepUp(user.id, body, step_up_challenge))) {
      return status(403, { message: t('errors.user.stepUpFailed') })
    }
    await resetUserIdentity(user.id)
    return status(204)
  },
  {
    beforeHandle: stepUpRateLimit,
    body: t.Object({
      confirm: t.Literal('erase-all-my-data'),
      code: t.Optional(t.String({ maxLength: 16 })),
      passkey: t.Optional(PasskeyAssertionSchema),
    }),
    detail: {
      tags: ['Users', 'Federation'],
      description:
        "Last-resort: wipe all of this user's encrypted data and clear " +
        'the federation identity so they can re-run identity setup. ' +
        'Requires a fresh step-up from `/me/identity/reset/step-up` (403 when it fails): the ' +
        'passkey assertion as `passkey`, or the emailed code as `code`. ' +
        'Session + passkeys survive; everything encrypted under the old ' +
        'seed is gone. Irreversible.',
      responses: { 204: NO_CONTENT },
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
      responses: { 200: jsonResponse(pendingRevocationsSchema, 'Queued revocations; empty outside a reset') },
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
      responses: { 200: jsonResponse(revocationFlushSchema, 'Whether each envelope was delivered') },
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
    return status(204)
  },
  {
    params: t.Object({ peerHandle: t.String() }),
    detail: {
      tags: ['Users', 'Federation'],
      description: 'Drop a queued revocation without delivering it.',
      responses: { 204: NO_CONTENT },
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
      responses: { 200: jsonResponse(identitySchema, "The caller's federation identity") },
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
      responses: { 200: jsonResponse(aliasSchema, 'The new alias and handle') },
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
      responses: { 200: jsonResponse(aliasAvailabilitySchema, 'False when taken or invalid') },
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
    return status(204)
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
      responses: { 204: NO_CONTENT },
    },
  },
)

/**
 * Update current user's display profile (cleartext first/last name).
 */
app.use(requireAuth).patch(
  '/me/profile',
  async ({ user, body, set }) => {
    await updateUserDisplayProfile(user.id, body)
    set.status = 200
    return status(204)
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
      responses: { 204: NO_CONTENT },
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
      responses: { 200: jsonResponse(kmVersionSchema, 'The current master-key version') },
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
      responses: { 200: jsonResponse(kmVersionSchema, 'The new master-key version') },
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
  async ({ user, body: { origin, ...patch } }) =>
    savePreferences(user.id, patch, origin),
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
  async ({ user }) => ({
    onboardingCompletedAt: await completeOnboarding(user.id),
  }),
  {
    detail: {
      tags: ['Users'],
      description: 'Mark onboarding as complete for the current user',
      responses: { 200: jsonResponse(onboardingSchema, 'When onboarding was completed') },
    },
  },
)

export default app
