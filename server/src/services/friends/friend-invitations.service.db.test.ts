import { describe, test, expect, beforeAll, afterAll, beforeEach } from 'bun:test'
import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { friendInvitations } from '../../schema/friend-invitations.schema'
import { generateId } from '../../lib/id'
import { buildHandle } from '../federation/federation.service'
import { sweepExpiredInvitations } from './friend-invitations.service'
import { handleIncomingFriendInvite } from './friends-inbound.service'

const RUN_SUFFIX = Math.random().toString(36).slice(2, 8)
const recipientId = generateId()
const recipientAlias = `invitee${RUN_SUFFIX}`
const recipientHandle = () => buildHandle(recipientAlias)
const remoteSender = `sender${RUN_SUFFIX}@remote.test`
const sender = { handle: remoteSender, signingKey: 'sk', encryptionKey: 'ek' } as any

const hourAgo = () => new Date(Date.now() - 60 * 60_000)

async function pendingInvite(expiresAt: Date | null) {
  await db.insert(friendInvitations).values({
    id: generateId(),
    fromHandle: remoteSender,
    toHandle: recipientHandle(),
    localUserId: recipientId,
    direction: 'incoming',
    status: 'pending',
    originServer: 'remote.test',
    expiresAt,
  })
}

const invitesFor = () =>
  db.select().from(friendInvitations).where(eq(friendInvitations.localUserId, recipientId))

beforeAll(async () => {
  await db.insert(users).values({
    id: recipientId,
    email: `${recipientAlias}@parchment.test`,
    alias: recipientAlias,
  })
})

beforeEach(async () => {
  await db.delete(friendInvitations).where(eq(friendInvitations.localUserId, recipientId))
})

afterAll(async () => {
  await db.delete(users).where(eq(users.id, recipientId))
})

describe('expired friend invitations', () => {
  test('a remote re-invite replaces an expired one', async () => {
    await pendingInvite(hourAgo())

    const result = await handleIncomingFriendInvite(remoteSender, recipientHandle(), sender, 'sig')

    expect(result.success).toBe(true)
    const rows = await invitesFor()
    expect(rows).toHaveLength(1)
    expect(rows[0].expiresAt!.getTime()).toBeGreaterThan(Date.now())
  })

  test('a live pending invite still blocks a duplicate', async () => {
    await pendingInvite(new Date(Date.now() + 60 * 60_000))

    const result = await handleIncomingFriendInvite(remoteSender, recipientHandle(), sender, 'sig')

    expect(result.success).toBe(false)
    expect(await invitesFor()).toHaveLength(1)
  })

  test('the sweep deletes expired invitations and keeps live ones', async () => {
    await pendingInvite(hourAgo())
    await pendingInvite(null)

    expect(await sweepExpiredInvitations()).toBeGreaterThanOrEqual(1)

    const rows = await invitesFor()
    expect(rows).toHaveLength(1)
    expect(rows[0].expiresAt).toBeNull()
  })
})
