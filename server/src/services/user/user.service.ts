/**
 * User Service
 *
 * Handles user account management including:
 * - User lookup
 * - Alias management
 * - Federation identity (keys)
 */

import { SQL, and, count, eq, isNull, or, sql } from 'drizzle-orm'
import { db, type Tx } from '../../db'
import { users } from '../../schema/users.schema'
import { usersToRoles } from '../../schema/users-roles.schema'
import type { SessionUser } from '../../types/user.types'
import { AnyPgColumn } from 'drizzle-orm/pg-core'
import { buildHandle } from '../federation/federation.service'
import { emit } from '../realtime/emit'
import { generateId } from '../../lib/id'
import { createInitialCollection } from '../library/collections.service'
import { purgeHandle, repointHandle } from '../identity/handle-references.service'

function lower(email: AnyPgColumn): SQL {
  return sql`lower(${email})`
}

export async function fetchUser(userId: string) {
  return (await db.select().from(users).where(eq(users.id, userId)))[0]
}

function emailMatches(email: string) {
  return eq(lower(users.email), email.toLowerCase())
}

export async function fetchUserByEmail(email: string) {
  return (await db.select().from(users).where(emailMatches(email)))[0]
}

const sessionUserColumns = {
  id: users.id,
  email: users.email,
  firstName: users.firstName,
  lastName: users.lastName,
  alias: users.alias,
  picture: users.picture,
  onboardingCompletedAt: users.onboardingCompletedAt,
} satisfies Record<keyof SessionUser, AnyPgColumn>

export async function fetchSessionUser(userId: string) {
  return (await db.select(sessionUserColumns).from(users).where(eq(users.id, userId)))[0]
}

export async function fetchSessionUserByEmail(email: string) {
  return (await db.select(sessionUserColumns).from(users).where(emailMatches(email)))[0]
}

/**
 * Get a user's full handle
 */
export async function getUserHandle(userId: string): Promise<string | null> {
  const user = await db
    .select({ alias: users.alias })
    .from(users)
    .where(eq(users.id, userId))
    .limit(1)

  if (!user[0]?.alias) return null
  return buildHandle(user[0].alias)
}

/**
 * Aliases are compared case-insensitively for availability, so `Bob` can't
 * be registered next to `bob` and pass for them in a friend list.
 */
export async function isAliasAvailable(
  alias: string,
  exceptUserId?: string,
): Promise<boolean> {
  const [existing] = await db
    .select({ id: users.id })
    .from(users)
    .where(eq(lower(users.alias), alias.toLowerCase()))
    .limit(1)
  return !existing || existing.id === exceptUserId
}

/**
 * Update a user's alias (username)
 */
export async function updateUserAlias(
  userId: string,
  alias: string,
): Promise<{ success: boolean; error?: string }> {
  if (!(await isAliasAvailable(alias, userId))) {
    return { success: false, error: 'Alias is already taken' }
  }

  await db.transaction(async (tx) => {
    const [current] = await tx
      .select({ alias: users.alias })
      .from(users)
      .where(eq(users.id, userId))
      .limit(1)
    await tx
      .update(users)
      .set({ alias, updatedAt: new Date() })
      .where(eq(users.id, userId))
    if (current?.alias === alias) return

    const newHandle = buildHandle(alias)
    await purgeHandle(tx, newHandle)
    if (current?.alias) {
      await repointHandle(tx, buildHandle(current.alias), newHandle)
    }
  })

  await emit.userProfile(
    'user:profile-updated',
    { id: userId, alias },
    userId,
  )

  return { success: true }
}

export class KeysAlreadyRegistered extends Error {
  constructor() {
    super('This account already has identity keys')
    this.name = 'KeysAlreadyRegistered'
  }
}

/**
 * Register a user's public keys. Keys that are already set only change
 * through a rotation commit or an identity reset, never by overwrite.
 */
export async function updateUserKeys(
  userId: string,
  signingKey: string,
  encryptionKey: string,
): Promise<void> {
  const [registered] = await db
    .update(users)
    .set({
      signingKey,
      encryptionKey,
      updatedAt: new Date(),
    })
    .where(
      and(
        eq(users.id, userId),
        or(isNull(users.signingKey), isNull(users.encryptionKey)),
      ),
    )
    .returning({ id: users.id })
  if (registered) return

  const [current] = await db
    .select({
      signingKey: users.signingKey,
      encryptionKey: users.encryptionKey,
    })
    .from(users)
    .where(eq(users.id, userId))
    .limit(1)
  if (
    current?.signingKey !== signingKey ||
    current?.encryptionKey !== encryptionKey
  ) {
    throw new KeysAlreadyRegistered()
  }
}

/**
 * Update the user's display profile fields. Names are cleartext — see
 * SECURITY.md for the scope of what IS encrypted. Passing `null` clears
 * the stored value.
 */
export async function updateUserDisplayProfile(
  userId: string,
  fields: {
    firstName?: string | null
    lastName?: string | null
    picture?: string | null
  },
): Promise<void> {
  const update: Record<string, unknown> = { updatedAt: new Date() }
  if ('firstName' in fields) update.firstName = fields.firstName
  if ('lastName' in fields) update.lastName = fields.lastName
  if ('picture' in fields) update.picture = fields.picture
  await db.update(users).set(update).where(eq(users.id, userId))

  await emit.userProfile(
    'user:profile-updated',
    { id: userId, ...fields },
    userId,
  )
}

/**
 * Get a user's public identity info
 */
export async function getUserIdentity(userId: string): Promise<{
  handle: string | null
  signingKey: string | null
  encryptionKey: string | null
  kmVersion: number
} | null> {
  const user = await db
    .select({
      alias: users.alias,
      signingKey: users.signingKey,
      encryptionKey: users.encryptionKey,
      kmVersion: users.kmVersion,
    })
    .from(users)
    .where(eq(users.id, userId))
    .limit(1)

  if (!user[0]) return null

  return {
    handle: user[0].alias ? buildHandle(user[0].alias) : null,
    signingKey: user[0].signingKey,
    encryptionKey: user[0].encryptionKey,
    kmVersion: user[0].kmVersion,
  }
}

export async function getLocalUserIdByAlias(
  alias: string,
): Promise<string | null> {
  const [user] = await db
    .select({ id: users.id })
    .from(users)
    .where(eq(users.alias, alias))
    .limit(1)

  return user?.id || null
}

export async function hasUsers(): Promise<boolean> {
  const [{ total }] = await db.select({ total: count() }).from(users)
  return total > 0
}

export interface NewUserFields {
  email: string
  firstName?: string
  lastName?: string
  picture?: string
}

export async function insertUserWithRoles(
  tx: Tx,
  fields: NewUserFields,
  roleIds: string[],
) {
  const [user] = await tx
    .insert(users)
    .values({ id: generateId(), ...fields })
    .returning()

  await tx
    .insert(usersToRoles)
    .values(roleIds.map((roleId) => ({ userId: user.id, roleId })))

  await createInitialCollection(tx, user.id)

  return user
}

export async function createOpenRegistrationUser(email: string) {
  return await db.transaction(async (tx) => {
    const [{ total }] = await tx.select({ total: count() }).from(users)
    return insertUserWithRoles(tx, { email }, [total === 0 ? 'admin' : 'user'])
  })
}
