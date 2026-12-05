/**
 * DB-backed check that a peer's realtime event only reaches a recipient when
 * the resource it names was shared with that recipient by the same sender.
 */

import { describe, test, expect, mock, beforeAll, afterAll, beforeEach } from 'bun:test'
import { eq } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { friendships } from '../../schema/friendships.schema'
import { incomingShares } from '../../schema/shares.schema'
import { generateId } from '../../lib/id'

const publish = mock((..._args: unknown[]) => ({ id: 'evt-1' }))
mock.module('./event-bus.service', () => ({ publish }))

const { handleIncomingRealtimeEvent } = await import('./federation-inbound')

const RUN_SUFFIX = Math.random().toString(36).slice(2, 8)
const BOB_ALIAS = `t_rt_bob_${RUN_SUFFIX}`
const MALLORY = `mallory_${RUN_SUFFIX}@peer.test`
const BEA = `bea_${RUN_SUFFIX}@peer.test`
const FROM_MALLORY = `c-mallory-${RUN_SUFFIX}`
const FROM_BEA = `c-bea-${RUN_SUFFIX}`

let bobId = ''

beforeAll(async () => {
  bobId = generateId()
  await db.insert(users).values({
    id: bobId,
    email: `t-rt-bob-${RUN_SUFFIX}@parchment.test`,
    alias: BOB_ALIAS,
    signingKey: 'sig',
    encryptionKey: 'enc',
  })
  for (const handle of [MALLORY, BEA]) {
    await db.insert(friendships).values({
      id: generateId(),
      userId: bobId,
      friendHandle: handle,
      friendEncryptionKey: 'enc',
      status: 'accepted',
    })
  }
  for (const [senderHandle, resourceId] of [
    [MALLORY, FROM_MALLORY],
    [BEA, FROM_BEA],
  ]) {
    await db.insert(incomingShares).values({
      id: generateId(),
      userId: bobId,
      senderHandle,
      resourceType: 'collection',
      resourceId,
      encryptedData: 'ct',
      nonce: 'n',
      status: 'accepted',
    })
  }
})

afterAll(async () => {
  if (bobId) await db.delete(users).where(eq(users.id, bobId))
})

beforeEach(() => publish.mockClear())

describe('peer realtime events about shared resources', () => {
  test('reach the recipient for a collection the sender shared', async () => {
    await handleIncomingRealtimeEvent(MALLORY, 'collection:updated', { id: FROM_MALLORY }, [BOB_ALIAS])

    expect(publish).toHaveBeenCalledTimes(1)
    expect((publish.mock.calls[0][2] as { localUserIds: string[] }).localUserIds).toEqual([bobId])
  })

  test('are dropped for a collection another friend shared', async () => {
    await handleIncomingRealtimeEvent(MALLORY, 'collection:deleted', { id: FROM_BEA }, [BOB_ALIAS])

    expect(publish).not.toHaveBeenCalled()
  })

  test('are dropped when the share was of a different resource type', async () => {
    await handleIncomingRealtimeEvent(
      MALLORY,
      'share:role-updated',
      { resourceType: 'route', resourceId: FROM_MALLORY },
      [BOB_ALIAS],
    )

    expect(publish).not.toHaveBeenCalled()
  })
})
