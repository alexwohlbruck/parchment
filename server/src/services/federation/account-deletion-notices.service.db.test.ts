import { afterAll, beforeAll, describe, expect, test } from 'bun:test'
import { eq, inArray, sql } from 'drizzle-orm'

const { db } = await import('../../db')
const { users } = await import('../../schema/users.schema')
const { userBlocks } = await import('../../schema/moderation.schema')
const { accountDeletionNotices } = await import('../../schema/account-deletion-notices.schema')
const { deleteAccount } = await import('../user/account-deletion.service')
const { getUserHandle } = await import('../user/user.service')
const { deliverDueNotices, handleAccountDeletedNotice } = await import(
  './account-deletion-notices.service'
)
const { NOTICE_MAX_ATTEMPTS } = await import('../../lib/federation/account-deletion')

const RUN = Math.random().toString(36).slice(2, 8)
const id = (name: string) => `${name}-${RUN}`
const PEER_A = `a-${RUN}.peer.test`
const PEER_B = `b-${RUN}.peer.test`

/** Every text row naming `handle` in a `%handle` column or as a block's author key. */
async function rowsNaming(handle: string): Promise<string[]> {
  const columns = (await db.execute(sql`
    SELECT table_name, column_name FROM information_schema.columns
    WHERE table_schema = 'public' AND data_type = 'text'
      AND table_name <> 'account_deletion_notices'
      AND (column_name LIKE '%handle' OR column_name = 'author_key')
  `)) as unknown as { table_name: string; column_name: string }[]

  const found: string[] = []
  for (const { table_name, column_name } of columns) {
    const value = column_name === 'author_key' ? `parchment:${handle.toLowerCase()}` : handle
    const rows = (await db.execute(
      sql`SELECT 1 FROM ${sql.identifier(table_name)} WHERE ${sql.identifier(column_name)} = ${value} LIMIT 1`,
    )) as unknown as unknown[]
    if (rows.length) found.push(`${table_name}.${column_name}`)
  }
  return found
}

describe('sending: deleting an account queues one notice per peer server', () => {
  const ME = id('del-sender')
  let myHandle = ''

  beforeAll(async () => {
    await db.insert(users).values({ id: ME, email: `${ME}@parchment.test`, alias: `snd${RUN}` })
    myHandle = (await getUserHandle(ME))!
    const ann = `ann@${PEER_A}`
    const bob = `bob@${PEER_A}`
    const cat = `cat@${PEER_B}`
    await db.execute(sql.raw(`
      INSERT INTO friendships (id, user_id, friend_handle) VALUES ('${id('f')}', '${ME}', '${ann}');
      INSERT INTO friend_invitations (id, from_handle, to_handle, local_user_id, direction, origin_server)
        VALUES ('${id('fi')}', '${cat}', '${myHandle}', '${ME}', 'incoming', '${PEER_B}');
      INSERT INTO shares (id, user_id, recipient_handle, resource_type, resource_id)
        VALUES ('${id('sh')}', '${ME}', '${bob}', 'collection', 'c1');
      INSERT INTO location_sharing_config (id, user_id, friend_handle) VALUES ('${id('lc')}', '${ME}', '${ann}');
    `))
  })

  afterAll(async () => {
    await db.delete(users).where(eq(users.id, ME))
    await db.delete(accountDeletionNotices).where(eq(accountDeletionNotices.handle, myHandle))
  })

  const notices = () =>
    db
      .select()
      .from(accountDeletionNotices)
      .where(eq(accountDeletionNotices.handle, myHandle))
      .orderBy(accountDeletionNotices.peerDomain)

  test('queues the handle for each distinct peer domain and outlives the user', async () => {
    expect(await deleteAccount(ME)).toBe('deleted')

    const queued = await notices()
    expect(queued.map((n) => n.peerDomain)).toEqual([PEER_A, PEER_B])
    expect(queued.every((n) => n.attempts === 0)).toBe(true)
  })

  test('a failed delivery backs off instead of dropping the notice', async () => {
    const now = new Date()
    await deliverDueNotices(async (domain) => {
      if (domain === PEER_A) throw new Error('peer down')
    }, now)

    const [left] = await notices()
    expect(left.peerDomain).toBe(PEER_A)
    expect(left.attempts).toBe(1)
    expect(left.lastError).toBe('peer down')
    expect(left.nextAttemptAt.getTime()).toBeGreaterThan(now.getTime())
  })

  test('a notice not yet due is left alone', async () => {
    const sent: string[] = []
    await deliverDueNotices(async (domain) => void sent.push(domain))
    expect(sent).not.toContain(PEER_A)
    expect(await notices()).toHaveLength(1)
  })

  test('gives up after the last attempt', async () => {
    await db
      .update(accountDeletionNotices)
      .set({ attempts: NOTICE_MAX_ATTEMPTS - 1, nextAttemptAt: new Date(0) })
      .where(eq(accountDeletionNotices.handle, myHandle))

    await deliverDueNotices(async () => {
      throw new Error('still down')
    })

    expect(await notices()).toEqual([])
  })
})

describe('receiving: a notice removes every local trace of the handle', () => {
  const LOCAL = id('del-receiver')
  const OTHER = id('del-receiver-2')
  const GONE = `gone${RUN}@${PEER_A}`
  const SURVIVOR = `keep${RUN}@${PEER_A}`
  let localHandle = ''

  beforeAll(async () => {
    await db.insert(users).values([
      { id: LOCAL, email: `${LOCAL}@parchment.test`, alias: `rcv${RUN}` },
      { id: OTHER, email: `${OTHER}@parchment.test`, alias: `rcw${RUN}` },
    ])
    localHandle = (await getUserHandle(LOCAL))!
    await db.execute(sql.raw(`
      INSERT INTO collections (id, user_id) VALUES ('${id('c')}', '${LOCAL}');
      INSERT INTO friendships (id, user_id, friend_handle, friend_name, friend_picture)
        VALUES ('${id('f1')}', '${LOCAL}', '${GONE}', 'Gone', 'https://${PEER_A}/a.webp'),
               ('${id('f2')}', '${LOCAL}', '${SURVIVOR}', 'Keep', null);
      INSERT INTO friend_invitations (id, from_handle, to_handle, local_user_id, direction, origin_server)
        VALUES ('${id('fi1')}', '${GONE}', '${localHandle}', '${LOCAL}', 'incoming', '${PEER_A}'),
               ('${id('fi2')}', '${localHandle}', '${GONE}', '${OTHER}', 'outgoing', '${PEER_A}');
      INSERT INTO shares (id, user_id, recipient_handle, resource_type, resource_id)
        VALUES ('${id('sh')}', '${LOCAL}', '${GONE}', 'collection', '${id('c')}');
      INSERT INTO incoming_shares (id, user_id, sender_handle, resource_type, resource_id, encrypted_data, nonce)
        VALUES ('${id('is')}', '${OTHER}', '${GONE}', 'collection', 'remote-c', 'x', 'x');
      INSERT INTO location_sharing_config (id, user_id, friend_handle) VALUES ('${id('lc')}', '${LOCAL}', '${GONE}');
      INSERT INTO encrypted_locations (id, user_id, for_friend_handle, encrypted_location, nonce)
        VALUES ('${id('el')}', '${LOCAL}', '${GONE}', 'x', 'x');
      INSERT INTO user_friend_pins (id, user_id, friend_handle, encrypted_pin, nonce)
        VALUES ('${id('fp')}', '${LOCAL}', '${GONE}', 'x', 'x');
      INSERT INTO pending_revocations (id, user_id, peer_handle) VALUES ('${id('pr')}', '${LOCAL}', '${GONE}');
      INSERT INTO user_blocks (id, user_id, author_key, label)
        VALUES ('${id('ub')}', '${OTHER}', 'parchment:${GONE.toLowerCase()}', 'Gone');
    `))
  })

  afterAll(async () => {
    await db.delete(users).where(inArray(users.id, [LOCAL, OTHER]))
  })

  test('the seed names the handle from every side', async () => {
    expect((await rowsNaming(GONE)).length).toBeGreaterThanOrEqual(9)
  })

  test('refuses a notice from a server that does not host the handle', async () => {
    expect(await handleAccountDeletedNotice(GONE, PEER_B)).toBe('not-hosted-by-sender')
    expect((await rowsNaming(GONE)).length).toBeGreaterThanOrEqual(9)
  })

  test('purges the handle and leaves other friends alone', async () => {
    expect(await handleAccountDeletedNotice(GONE, PEER_A.toUpperCase())).toBe('purged')

    expect(await rowsNaming(GONE)).toEqual([])
    expect(await rowsNaming(SURVIVOR)).toEqual(['friendships.friend_handle'])
    expect(await db.select().from(userBlocks).where(eq(userBlocks.userId, OTHER))).toEqual([])
  })

  test('is idempotent', async () => {
    expect(await handleAccountDeletedNotice(GONE, PEER_A)).toBe('purged')
    expect(await rowsNaming(GONE)).toEqual([])
  })
})
