import { afterAll, beforeAll, describe, expect, test } from 'bun:test'
import { eq, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { contentReports } from '../../schema/moderation.schema'
import { friendInvitations } from '../../schema/friend-invitations.schema'
import { incomingShares } from '../../schema/shares.schema'
import { parchmentAuthorKey } from '../../lib/moderation/author-key'
import { getInvitations } from '../friends/friend-invitations.service'
import { getIncomingShares, getPendingIncomingShares } from '../sharing/sharing.service'
import { getSharedCollections } from '../library/collections.service'
import { collections } from '../../schema/library.schema'
import { shares } from '../../schema/shares.schema'
import {
  addBlock,
  blockedAuthorKeys,
  reportedContentKeys,
  createReport,
  listBlocks,
  listReports,
  removeBlock,
  setReportStatus,
} from './moderation.service'

const RUN = Math.random().toString(36).slice(2, 8)
const ME = `mod-me-${RUN}`
const MODERATOR = `mod-admin-${RUN}`
const OWNER = `mod-owner-${RUN}`
const SPAMMER = `Spammer${RUN}@peer.test`
const FRIEND = `friend${RUN}@peer.test`
const reportIds: string[] = []

beforeAll(async () => {
  await db.insert(users).values([
    { id: ME, email: `${ME}@parchment.test` },
    { id: MODERATOR, email: `${MODERATOR}@parchment.test` },
    { id: OWNER, email: `${OWNER}@parchment.test` },
  ])
  await db.insert(collections).values({ id: `col-${RUN}`, userId: OWNER })
  await db.insert(shares).values({
    id: `sh-${RUN}`,
    userId: OWNER,
    recipientHandle: `me${RUN}@parchment.test`,
    recipientUserId: ME,
    resourceType: 'collection',
    resourceId: `col-${RUN}`,
    status: 'accepted',
  })
  await db.insert(friendInvitations).values(
    [SPAMMER, FRIEND].map((from, i) => ({
      id: `inv-${i}-${RUN}`,
      fromHandle: from,
      toHandle: `me${RUN}@parchment.test`,
      localUserId: ME,
      direction: 'incoming' as const,
      originServer: 'peer.test',
    })),
  )
  await db.insert(incomingShares).values({
    id: `in-owner-${RUN}`,
    userId: ME,
    senderHandle: SPAMMER,
    shareId: `sh-${RUN}`,
    resourceType: 'collection',
    resourceId: `col-${RUN}`,
    encryptedData: 'x',
    nonce: 'x',
    status: 'accepted',
  })
  await db.insert(incomingShares).values(
    [SPAMMER, FRIEND].map((from, i) => ({
      id: `in-${i}-${RUN}`,
      userId: ME,
      senderHandle: from,
      resourceType: 'collection',
      resourceId: `c-${i}`,
      encryptedData: 'x',
      nonce: 'x',
    })),
  )
})

afterAll(async () => {
  if (reportIds.length) await db.delete(contentReports).where(inArray(contentReports.id, reportIds))
  await db.delete(users).where(inArray(users.id, [ME, MODERATOR, OWNER]))
})

describe('blocks', () => {
  test("hide a blocked Parchment user's invitations and shares, whatever the handle's case", async () => {
    expect(await getSharedCollections(ME)).toHaveLength(1)
    const block = await addBlock(ME, parchmentAuthorKey(SPAMMER), 'Spammer')

    expect((await getInvitations(ME, 'incoming')).map((i) => i.fromHandle)).toEqual([FRIEND])
    expect((await getIncomingShares(ME)).map((s) => s.senderHandle)).toEqual([FRIEND])
    expect((await getPendingIncomingShares(ME)).map((s) => s.senderHandle)).toEqual([FRIEND])
    expect(await getSharedCollections(ME)).toEqual([])

    expect(await removeBlock(ME, block.id)).toBe(true)
    expect(await getInvitations(ME, 'incoming')).toHaveLength(2)
  })

  test('blocking again renames the entry rather than duplicating it', async () => {
    await addBlock(ME, 'osm:7', 'mapper')
    await addBlock(ME, 'osm:7', 'Mapper Seven')

    expect((await listBlocks(ME)).map((b) => b.label)).toEqual(['Mapper Seven'])
    expect(await blockedAuthorKeys(ME)).toEqual(new Set(['osm:7']))
  })

  test("can't remove someone else's block", async () => {
    const [block] = await listBlocks(ME)
    expect(await removeBlock(MODERATOR, block.id)).toBe(false)
  })
})

describe('reports', () => {
  test('are filed open and can be resolved and reopened', async () => {
    const { id } = await createReport(ME, {
      contentType: 'review',
      contentId: 'rev-1',
      authorKey: 'mangrove:Sam',
      reason: 'spam',
      details: '  buy now  ',
      context: { text: 'Buy now!', placeName: 'Cafe' },
    })
    reportIds.push(id)
    expect(await reportedContentKeys(ME)).toContain('review:rev-1')

    const open = await listReports({ status: 'open', limit: 100 })
    const filed = open.data.find((r) => r.id === id)!
    expect(filed).toMatchObject({
      reporterId: ME,
      reporterEmail: `${ME}@parchment.test`,
      details: 'buy now',
      context: { text: 'Buy now!', placeName: 'Cafe' },
      resolvedAt: null,
    })

    expect(await setReportStatus(id, 'resolved', MODERATOR)).toBe(true)
    const [resolved] = await db.select().from(contentReports).where(eq(contentReports.id, id))
    expect(resolved).toMatchObject({ status: 'resolved', resolvedBy: MODERATOR })
    expect(resolved.resolvedAt).toBeInstanceOf(Date)

    expect(await setReportStatus(id, 'open', MODERATOR)).toBe(true)
    const [reopened] = await db.select().from(contentReports).where(eq(contentReports.id, id))
    expect(reopened).toMatchObject({ status: 'open', resolvedBy: null, resolvedAt: null })
  })

  test('an unknown report is not found', async () => {
    expect(await setReportStatus(`missing-${RUN}`, 'dismissed', MODERATOR)).toBe(false)
  })
})
