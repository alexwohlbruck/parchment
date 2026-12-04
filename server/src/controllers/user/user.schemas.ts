/**
 * What the user routes send, for the API reference. Documentation only:
 * nothing here validates a response. Each schema is checked against the
 * service's type at compile time, so the two cannot drift.
 */

import { t } from 'elysia'
import { inSync, literals, nullable, timestamp, type InSync } from '../api-docs.schemas'
import type { User } from '../../schema/users.schema'
import type { Role } from '../../schema/roles.schema'
import type { Permission } from '../../schema/permissions.schema'
import type { PendingRevocationRow, FlushResultItem } from '../../types/revocations.types'
import type {
  getUserDetail,
  impersonateUser,
  inviteUser,
  listUsersPage,
  updateUserAsAdmin,
} from '../../services/user/user-admin.service'
import type { listRolePermissions, listRoleUsers } from '../../services/user/role.service'
import type { getUserIdentity } from '../../services/user/user.service'
import type { Tier } from '../../types/subscription.types'

type Result<F extends (...args: never[]) => unknown> = Awaited<ReturnType<F>>
type Accepted<R> = Exclude<R, { rejected: string }>


const TIERS = ['free', 'basic', 'premium'] as const satisfies readonly Tier[]

const userFields = {
  id: t.String(),
  email: t.String(),
  firstName: nullable(t.String()),
  lastName: nullable(t.String()),
  picture: nullable(t.String()),
  alias: nullable(t.String({ description: 'The federation handle without its domain.' })),
  signingKey: nullable(t.String({ description: 'Ed25519 public key, base64.' })),
  encryptionKey: nullable(t.String({ description: 'X25519 public key, base64.' })),
  kmVersion: t.Number({ description: 'The master-key version the public keys belong to.' }),
  polarCustomerId: nullable(t.String()),
  onboardingCompletedAt: nullable(timestamp()),
  createdAt: nullable(timestamp()),
  updatedAt: nullable(timestamp()),
}

export const userSchema = t.Object(userFields)
inSync<InSync<typeof userSchema, User>>()

const userSummaryFields = {
  id: t.String(),
  firstName: nullable(t.String()),
  lastName: nullable(t.String()),
  email: t.String(),
  picture: nullable(t.String()),
}

export const subscriptionSchema = t.Object({
  isPremium: t.Boolean(),
  isBasic: t.Boolean(),
  hasSubscription: t.Boolean(),
  tier: literals(TIERS),
})

export const roleSchema = t.Object({
  id: t.String(),
  name: t.String(),
  description: t.String(),
  isDefault: t.Boolean({ description: 'Built in; cannot be edited or deleted.' }),
})
inSync<InSync<typeof roleSchema, Role>>()

export const permissionSchema = t.Object({ id: t.String(), name: t.String() })
inSync<InSync<typeof permissionSchema, Permission>>()

const roleRef = t.Object({ id: t.String(), name: t.String() })

const listedUserFields = {
  id: t.String(),
  email: t.String(),
  firstName: nullable(t.String()),
  lastName: nullable(t.String()),
  alias: nullable(t.String()),
  picture: nullable(t.String()),
  createdAt: nullable(timestamp()),
  onboardingCompletedAt: nullable(timestamp()),
  sessionCount: t.Number(),
}
const listedUserSchema = t.Object(listedUserFields)
type ListedUser = Result<typeof listUsersPage>['data'][number]
inSync<InSync<typeof listedUserSchema, Omit<ListedUser, 'roles'>>>()

export const userPageSchema = t.Object({
  data: t.Array(t.Object({ ...listedUserFields, roles: t.Array(roleRef) })),
  total: t.Number(),
  page: t.Number(),
  limit: t.Number(),
})

export const userWithRolesSchema = t.Object({ ...userFields, roles: t.Array(roleSchema) })
inSync<InSync<typeof userWithRolesSchema, Accepted<Result<typeof inviteUser>>['user']>>()

export const userWithRoleRefsSchema = t.Object({ ...userFields, roles: t.Array(roleRef) })
inSync<InSync<typeof userWithRoleRefsSchema, Accepted<Result<typeof updateUserAsAdmin>>['user']>>()

export const userDetailSchema = t.Object({
  id: t.String(),
  email: t.String(),
  firstName: nullable(t.String()),
  lastName: nullable(t.String()),
  alias: nullable(t.String()),
  picture: nullable(t.String()),
  createdAt: nullable(timestamp()),
  roles: t.Array(t.Object({ id: t.String(), name: t.String(), description: t.String() })),
  permissions: t.Array(permissionSchema),
  sessionCount: t.Number(),
})
inSync<InSync<typeof userDetailSchema, NonNullable<Result<typeof getUserDetail>>>>()

const rolePermissionSchema = t.Object({ id: t.String(), name: t.String(), isDefault: t.Boolean() })
inSync<InSync<typeof rolePermissionSchema, Result<typeof listRolePermissions>[number]>>()

const userSummarySchema = t.Object(userSummaryFields)
inSync<InSync<typeof userSummarySchema, Result<typeof listRoleUsers>[number]>>()

export const roleDetailSchema = t.Object({
  ...roleSchema.properties,
  permissions: t.Array(rolePermissionSchema),
  users: t.Array(userSummarySchema, { description: 'Users holding the role.' }),
})

export const permissionDetailSchema = t.Object({
  ...permissionSchema.properties,
  roles: t.Array(roleSchema, { description: 'Roles that grant the permission.' }),
})

/** Polar data for an admin; every field is empty when the user has never subscribed. */
export const userBillingSchema = t.Object({
  customer: t.Optional(
    t.Object({ email: t.String(), name: nullable(t.String()), avatarUrl: nullable(t.String()) }),
  ),
  subscription: nullable(
    t.Object({
      id: t.String(),
      status: t.String(),
      tier: literals(TIERS),
      productName: t.String(),
      amount: t.Number({ description: 'Minor units of `currency`.' }),
      currency: t.String(),
      interval: t.String(),
      currentPeriodStart: nullable(timestamp()),
      currentPeriodEnd: nullable(timestamp()),
      cancelAtPeriodEnd: t.Boolean(),
      canceledAt: nullable(timestamp()),
      startedAt: nullable(timestamp()),
    }),
  ),
  orders: t.Array(
    t.Object({
      id: t.String(),
      status: t.String(),
      amount: t.Number(),
      currency: t.String(),
      createdAt: nullable(timestamp()),
      billingReason: nullable(t.String()),
    }),
    { description: 'The 10 most recent.' },
  ),
  portalUrl: nullable(t.String({ description: "The user's Polar customer portal." })),
})

export const impersonationSchema = t.Object({
  sessionId: t.String({ description: 'A session token for the target user.' }),
  user: userSummarySchema,
})
inSync<InSync<typeof impersonationSchema, NonNullable<Result<typeof impersonateUser>>>>()

export const webauthnRequestOptionsSchema = t.Object(
  {
    challenge: t.String(),
    timeout: t.Optional(t.Number()),
    rpId: t.Optional(t.String()),
    allowCredentials: t.Optional(t.Array(t.Object({}, { additionalProperties: true }))),
    userVerification: t.Optional(t.String()),
    extensions: t.Optional(t.Object({}, { additionalProperties: true })),
  },
  { additionalProperties: true, description: 'WebAuthn `PublicKeyCredentialRequestOptionsJSON`.' },
)

export const stepUpChallengeSchema = t.Union([
  t.Object({ method: t.Literal('passkey'), options: webauthnRequestOptionsSchema }),
  t.Object({ method: t.Literal('email') }, { description: 'A one-time code was emailed.' }),
])

export const pendingRevocationsSchema = t.Object({
  revocations: t.Array(t.Object({ id: t.String(), peerHandle: t.String(), createdAt: timestamp() })),
})
inSync<InSync<typeof pendingRevocationsSchema, { revocations: PendingRevocationRow[] }>>()

export const revocationFlushSchema = t.Object({
  results: t.Array(
    t.Object({ peerHandle: t.String(), delivered: t.Boolean(), error: t.Optional(t.String()) }),
  ),
})
inSync<InSync<typeof revocationFlushSchema, { results: FlushResultItem[] }>>()

export const identitySchema = t.Object({
  handle: nullable(t.String({ description: '`alias@domain`; null until an alias is set.' })),
  signingKey: nullable(t.String()),
  encryptionKey: nullable(t.String()),
  kmVersion: t.Number(),
  domain: t.String({ description: "This server's federation domain." }),
})
inSync<InSync<typeof identitySchema, NonNullable<Result<typeof getUserIdentity>> & { domain: string }>>()

export const aliasSchema = t.Object({ alias: t.String(), handle: t.String() })
export const aliasAvailabilitySchema = t.Object({ available: t.Boolean() })
export const kmVersionSchema = t.Object({ kmVersion: t.Number() })
export const onboardingSchema = t.Object({ onboardingCompletedAt: timestamp() })

export { jsonResponse } from '../../types/api-response.types'
