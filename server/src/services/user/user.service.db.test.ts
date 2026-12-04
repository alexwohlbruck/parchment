import { describe, test, expect, beforeAll, afterAll } from 'bun:test'
import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { usersToRoles } from '../../schema/users-roles.schema'
import { roles } from '../../schema/roles.schema'
import { collections } from '../../schema/library.schema'
import { insertUserWithRoles } from './user.service'

const RUN_SUFFIX = Math.random().toString(36).slice(2, 8)
const ROLE_ID = `test-role-${RUN_SUFFIX}`
const created: string[] = []

beforeAll(async () => {
  await db.insert(roles).values({ id: ROLE_ID, name: ROLE_ID, description: '' })
})

afterAll(async () => {
  for (const id of created) await db.delete(users).where(eq(users.id, id))
  await db.delete(roles).where(eq(roles.id, ROLE_ID))
})

describe('insertUserWithRoles against the real tables', () => {
  test('creates the user with its roles and a first collection', async () => {
    const user = await db.transaction((tx) =>
      insertUserWithRoles(tx, { email: `ok-${RUN_SUFFIX}@parchment.test` }, [ROLE_ID]),
    )
    created.push(user.id)

    const roleRows = await db
      .select({ roleId: usersToRoles.roleId })
      .from(usersToRoles)
      .where(eq(usersToRoles.userId, user.id))
    const collectionRows = await db
      .select({ id: collections.id })
      .from(collections)
      .where(eq(collections.userId, user.id))

    expect(roleRows).toEqual([{ roleId: ROLE_ID }])
    expect(collectionRows).toHaveLength(1)
  })

  test('leaves no user behind when a later write fails', async () => {
    const email = `rollback-${RUN_SUFFIX}@parchment.test`

    await expect(
      db.transaction((tx) => insertUserWithRoles(tx, { email }, ['no-such-role'])),
    ).rejects.toThrow()

    expect(await db.select().from(users).where(eq(users.email, email))).toEqual([])
  })
})
