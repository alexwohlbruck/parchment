import { afterAll, beforeAll, describe, expect, mock, test } from 'bun:test'
import { eq, sql } from 'drizzle-orm'

const deletedBlobs: string[] = []
mock.module('../storage/storage.service', () => ({
  blobStore: { delete: async (key: string) => void deletedBlobs.push(key) },
  keyFromUrl: (url: string | null) => url?.replace('https://files.test/', '') ?? null,
  publicUrl: (key: string) => `https://files.test/${key}`,
}))
const revokedTokens: string[] = []
mock.module('../osm/osm-account.service', () => ({
  osmAccountToken: async () => 'osm-token',
  revokeOsmToken: async (token: string) => void revokedTokens.push(token),
}))

const { db } = await import('../../db')
const { users } = await import('../../schema/users.schema')
const { contentReports } = await import('../../schema/moderation.schema')
const { usersToRoles } = await import('../../schema/users-roles.schema')
const { roles } = await import('../../schema/roles.schema')
const { deleteAccount } = await import('./account-deletion.service')
const { getUserHandle } = await import('./user.service')

const RUN = Math.random().toString(36).slice(2, 8)
const ME = `del-me-${RUN}`
const FRIEND = `del-friend-${RUN}`
let MY_HANDLE = ''
let FRIEND_HANDLE = ''
const id = (name: string) => `${name}-${RUN}`

async function seed() {
  await db.insert(users).values([
    { id: ME, email: `${ME}@parchment.test`, alias: `me${RUN}`, picture: `https://files.test/avatars/${ME}/a.webp` },
    { id: FRIEND, email: `${FRIEND}@parchment.test`, alias: `friend${RUN}` },
  ])
  MY_HANDLE = (await getUserHandle(ME))!
  FRIEND_HANDLE = (await getUserHandle(FRIEND))!
  await db.execute(sql.raw(`
    INSERT INTO roles (id, name, description) VALUES ('user', 'user', '') ON CONFLICT DO NOTHING;
    INSERT INTO users_roles (user_id, role_id) VALUES ('${ME}', 'user');
    INSERT INTO sessions (id, user_id, expires_at) VALUES ('${id('s')}', '${ME}', now() + interval '1 day');
    INSERT INTO devices (user_id, id, session_id, platform, form_factor) VALUES ('${ME}', '${id('d')}', '${id('s')}', 'ios', 'phone');
    INSERT INTO push_tokens (id, user_id, device_id, kind, token) VALUES ('${id('pt')}', '${ME}', '${id('d')}', 'apns', '${id('tok')}');
    INSERT INTO device_wrap_secrets (user_id, device_id, secret) VALUES ('${ME}', '${id('d')}', 'x');
    INSERT INTO passkeys (id, name, public_key, user_id, counter, device_type, transports) VALUES ('${id('pk')}', 'k', 'k', '${ME}', 0, 'single', '[]');
    INSERT INTO wrapped_master_keys (user_id, credential_id, wrapped_km, slot_signature) VALUES ('${ME}', '${id('pk')}', 'x', 'x');
    INSERT INTO user_encryption_key (id, user_id, public_key) VALUES ('${id('uek')}', '${ME}', 'x');
    INSERT INTO encrypted_user_blobs (user_id, blob_type, encrypted_blob, nonce) VALUES ('${ME}', 'search-history', 'x', 'x');
    INSERT INTO tokens (id, user_id, type) VALUES ('${id('t')}', '${ME}', 'otp');
    INSERT INTO access_tokens (id, user_id, kind, name, scopes, token_hash, hint) VALUES ('${id('at')}', '${ME}', 'personal', 'n', '{}', '${id('hash')}', 'h');
    INSERT INTO collections (id, user_id) VALUES ('${id('c')}', '${ME}');
    INSERT INTO bookmarks (id, external_ids, name, user_id, geometry) VALUES ('${id('b')}', '{}', 'Home', '${ME}', ST_GeomFromText('POINT(0 0)', 4326));
    INSERT INTO bookmarks_collections (bookmark_id, collection_id) VALUES ('${id('b')}', '${id('c')}');
    INSERT INTO encrypted_points (id, collection_id, user_id, encrypted_data, nonce) VALUES ('${id('ep')}', '${id('c')}', '${ME}', 'x', 'x');
    INSERT INTO collection_archives (user_id, collection_id) VALUES ('${ME}', '${id('c')}');
    INSERT INTO canvases (id, user_id) VALUES ('${id('cv')}', '${ME}');
    INSERT INTO layer_groups (id, name, "order", user_id) VALUES ('${id('lg')}', 'g', 0, '${ME}');
    INSERT INTO layers (id, name, "order", configuration, user_id) VALUES ('${id('l')}', 'l', 0, '{}', '${ME}');
    INSERT INTO default_layer_user_state (user_id, template_id, type) VALUES ('${ME}', 't', 'layer');
    INSERT INTO routes (id, user_id) VALUES ('${id('r')}', '${ME}');
    INSERT INTO saved_trips (id, user_id) VALUES ('${id('st')}', '${ME}');
    INSERT INTO planned_trips (id, user_id, request, trip, expires_at) VALUES ('${id('pl')}', '${ME}', '{}', '{}', now() + interval '1 day');
    INSERT INTO user_vehicles (id, user_id, type) VALUES ('${id('v')}', '${ME}', 'car');
    INSERT INTO user_preferences (user_id) VALUES ('${ME}');
    INSERT INTO ask_usage (user_id, month, key_source) VALUES ('${ME}', '2026-12', 'server');
    INSERT INTO osm_edits (id, user_id, action, osm_type, osm_id, changeset_id, tags) VALUES ('${id('oe')}', '${ME}', 'modify', 'node', '1', '1', '{}');
    INSERT INTO web_place_listings (id, user_id, place, expires_at) VALUES ('${id('wl')}', '${ME}', '{}', now());
    INSERT INTO integrations (id, user_id, integration_id, capabilities, scheme) VALUES ('${id('i')}', '${ME}', 'dawarich', '[]', 'user-e2ee');
    INSERT INTO user_friend_pins (id, user_id, friend_handle, encrypted_pin, nonce) VALUES ('${id('fp')}', '${ME}', '${FRIEND_HANDLE}', 'x', 'x');
    INSERT INTO pending_revocations (id, user_id, peer_handle) VALUES ('${id('pr')}', '${ME}', '${FRIEND_HANDLE}');
    INSERT INTO device_transfer_sessions (id, user_id, receiver_ephemeral_pub, expires_at) VALUES ('${id('dt')}', '${ME}', 'x', now());
    INSERT INTO location_sharing_settings (user_id) VALUES ('${ME}');

    -- Both sides of a friendship, a share each way, and live location each way.
    INSERT INTO friendships (id, user_id, friend_handle) VALUES ('${id('f1')}', '${ME}', '${FRIEND_HANDLE}'), ('${id('f2')}', '${FRIEND}', '${MY_HANDLE}');
    INSERT INTO friend_invitations (id, from_handle, to_handle, local_user_id, direction, origin_server) VALUES ('${id('fi')}', '${MY_HANDLE}', '${FRIEND_HANDLE}', '${FRIEND}', 'incoming', 'parchment.test');
    INSERT INTO shares (id, user_id, recipient_handle, recipient_user_id, resource_type, resource_id) VALUES ('${id('sh')}', '${ME}', '${FRIEND_HANDLE}', '${FRIEND}', 'collection', '${id('c')}');
    INSERT INTO incoming_shares (id, user_id, sender_handle, share_id, resource_type, resource_id, encrypted_data, nonce) VALUES ('${id('is')}', '${FRIEND}', '${MY_HANDLE}', '${id('sh')}', 'collection', '${id('c')}', 'x', 'x');
    INSERT INTO location_sharing_config (id, user_id, friend_handle) VALUES ('${id('lc1')}', '${ME}', '${FRIEND_HANDLE}'), ('${id('lc2')}', '${FRIEND}', '${MY_HANDLE}');
    INSERT INTO encrypted_locations (id, user_id, for_friend_handle, encrypted_location, nonce) VALUES ('${id('el1')}', '${ME}', '${FRIEND_HANDLE}', 'x', 'x'), ('${id('el2')}', '${FRIEND}', '${MY_HANDLE}', 'x', 'x');

    INSERT INTO user_blocks (id, user_id, author_key, label) VALUES ('${id('ub')}', '${ME}', 'osm:1', 'mapper');
    INSERT INTO content_reports (id, reporter_id, content_type, content_id, reason) VALUES ('${id('cr')}', '${ME}', 'review', 'rev-1', 'spam');
  `))
}

/** Every row in the schema that still names `userId` or `handle`, as `table.column`. */
async function leftovers(userId: string, handle: string): Promise<string[]> {
  const columns = (await db.execute(sql`
    SELECT table_name, column_name FROM information_schema.columns
    WHERE table_schema = 'public' AND data_type = 'text'
      AND (column_name LIKE '%user_id' OR column_name LIKE '%handle' OR column_name IN ('reporter_id', 'resolved_by'))
  `)) as unknown as { table_name: string; column_name: string }[]

  const found: string[] = []
  for (const { table_name, column_name } of columns) {
    const value = column_name.endsWith('handle') ? handle : userId
    const rows = (await db.execute(
      sql`SELECT 1 FROM ${sql.identifier(table_name)} WHERE ${sql.identifier(column_name)} = ${value} LIMIT 1`,
    )) as unknown as unknown[]
    if (rows.length) found.push(`${table_name}.${column_name}`)
  }
  return found
}

beforeAll(seed)

afterAll(async () => {
  await db.delete(contentReports).where(eq(contentReports.id, id('cr')))
  await db.delete(users).where(eq(users.id, FRIEND))
  await db.delete(users).where(eq(users.id, ME))
})

describe('deleteAccount against the real schema', () => {
  test('the seed touches the user from every side', async () => {
    expect((await leftovers(ME, MY_HANDLE)).length).toBeGreaterThan(30)
  })

  test('leaves no row that names the user or their handle', async () => {
    expect(await deleteAccount(ME)).toBe('deleted')

    expect(await leftovers(ME, MY_HANDLE)).toEqual([])
    expect(await db.select().from(users).where(eq(users.id, ME))).toEqual([])
  })

  test("removes what they shared from friends' lists and keeps the friend's own data", async () => {
    const [{ shares }] = (await db.execute(
      sql`SELECT count(*)::int AS shares FROM incoming_shares WHERE user_id = ${FRIEND}`,
    )) as unknown as { shares: number }[]
    expect(shares).toBe(0)
    expect(await db.select({ id: users.id }).from(users).where(eq(users.id, FRIEND))).toEqual([{ id: FRIEND }])
  })

  test('keeps their reports without their name', async () => {
    const [report] = await db.select().from(contentReports).where(eq(contentReports.id, id('cr')))
    expect(report.reporterId).toBeNull()
  })

  test('cleans up the avatar file and revokes the OpenStreetMap token', () => {
    expect(deletedBlobs).toEqual([`avatars/${ME}/a.webp`])
    expect(revokedTokens).toEqual(['osm-token'])
  })

  test('refuses to delete the only admin', async () => {
    const admin = `del-admin-${RUN}`
    const otherAdmins = await db
      .select({ userId: usersToRoles.userId })
      .from(usersToRoles)
      .where(eq(usersToRoles.roleId, 'admin'))
    await db.insert(roles).values({ id: 'admin', name: 'admin', description: '' }).onConflictDoNothing()
    await db.insert(users).values({ id: admin, email: `${admin}@parchment.test` })
    await db.delete(usersToRoles).where(eq(usersToRoles.roleId, 'admin'))
    await db.insert(usersToRoles).values({ userId: admin, roleId: 'admin' })
    try {
      expect(await deleteAccount(admin)).toBe('last-admin')
      expect(await db.select({ id: users.id }).from(users).where(eq(users.id, admin))).toHaveLength(1)
    } finally {
      await db.delete(users).where(eq(users.id, admin))
      if (otherAdmins.length) {
        await db.insert(usersToRoles).values(otherAdmins.map(({ userId }) => ({ userId, roleId: 'admin' })))
      }
    }
  })
})
