import { describe, test, expect, mock, beforeEach } from 'bun:test'

const VIEWER = { id: 'viewer-id', handle: 'viewer@parchment.test' }
const SHARER_HANDLE = 'sharer@parchment.test'
const PHONE = {
  userId: 'sharer-id',
  id: 'phone',
  sessionId: 'phone-session',
  platform: 'ios',
  isPrimary: true,
}

let friends = true
let share: { enabled: boolean; expiresAt: Date | null } | null = { enabled: true, expiresAt: null }
let primary: typeof PHONE | null = PHONE
let routable = true
let notifyOnLook = false
let held: { updatedAt: Date } | null = null

const pushes: Array<{ device: unknown; message: Record<string, unknown> }> = []
const events: Array<{ event: string; payload: unknown; userId: string; sessionId: string }> = []

mock.module('../friends/friendships.service', () => ({
  isFriend: async () => friends,
  findLocalUserIdByHandle: async (handle: string) => (handle === SHARER_HANDLE ? 'sharer-id' : null),
}))
mock.module('../federation/federation.service', () => ({
  isLocalHandle: (handle: string) => handle.endsWith('@parchment.test'),
}))
mock.module('../devices/devices.service', () => ({
  primaryDevice: async () => primary,
  getDevice: async (_userId: string, id: string) => (id === PHONE.id ? PHONE : null),
  listDevices: async () => [PHONE],
  deviceForSession: async (sessionId: string) =>
    sessionId === PHONE.sessionId ? PHONE : { ...PHONE, id: 'ipad', sessionId },
}))
mock.module('../push/push.service', () => ({
  canLocate: async () => routable,
  sendToDevice: async (device: unknown, message: Record<string, unknown>) => {
    pushes.push({ device, message })
    return 'sent'
  },
}))
mock.module('../push/push-tokens.service', () => ({
  pushTokensForDevice: async () => [{ kind: 'apns', locale: 'es-ES' }],
}))
mock.module('../realtime/registry.service', () => ({ socketsForUser: () => [] }))
mock.module('../realtime/emit', () => ({
  emit: {
    session: (event: string, payload: unknown, userId: string, sessionId: string) =>
      events.push({ event, payload, userId, sessionId }),
    user: () => undefined,
  },
}))
mock.module('./location-e2ee.service', () => ({
  clearStoredLocation: async () => undefined,
  getEncryptedLocationForFriend: async () => held,
  getLocationSharingConfigForFriend: async () => share,
  getLocationSharingConfigs: async () => (share ? [share] : []),
}))
mock.module('./location-settings.service', () => ({
  getNotifyOnLook: async () => notifyOnLook,
  heldOnRequestLocations: async () => [],
}))

const service = await import('./location-request.service')

let clock = 1_000_000
const advanceAnHour = () => (clock += 60 * 60_000)

beforeEach(() => {
  friends = true
  share = { enabled: true, expiresAt: null }
  primary = PHONE
  routable = true
  notifyOnLook = false
  held = null
  pushes.length = 0
  events.length = 0
  advanceAnHour()
})

async function ask(viewer = VIEWER, reason: 'open' | 'live' = 'open', now = clock) {
  return service.requestFriendLocation(viewer, SHARER_HANDLE, reason, now)
}

describe('requestFriendLocation — who may ask', () => {
  test('anyone but a friend sharing with the caller is not found', async () => {
    friends = false
    expect((await ask()).kind).toBe('not-found')
    friends = true
    share = null
    expect((await ask()).kind).toBe('not-found')
    share = { enabled: true, expiresAt: new Date(0) }
    expect((await ask()).kind).toBe('not-found')
  })

  test('a friend on another server is not found', async () => {
    const outcome = await service.requestFriendLocation(VIEWER, 'sharer@remote.test', 'open', clock)
    expect(outcome.kind).toBe('not-found')
  })
})

describe('requestFriendLocation — answers', () => {
  test('no primary, or no way to wake it, is unavailable and sends nothing', async () => {
    primary = null
    expect(await ask()).toMatchObject({ kind: 'answer', answer: { status: 'unavailable' } })
    primary = PHONE
    routable = false
    expect(await ask()).toMatchObject({ kind: 'answer', answer: { status: 'unavailable' } })
    expect(pushes).toHaveLength(0)
    expect(events).toHaveLength(0)
  })

  test('a request reaches only the primary session and pushes just its id', async () => {
    const outcome = await ask()
    if (outcome.kind !== 'answer') throw new Error(outcome.kind)
    expect(outcome.answer.status).toBe('requested')
    expect(outcome.answer.expiresAt.getTime() - outcome.answer.requestedAt.getTime()).toBe(20_000)
    expect(events).toEqual([
      {
        event: 'location:requested',
        payload: { requestId: outcome.answer.requestId },
        userId: 'sharer-id',
        sessionId: 'phone-session',
      },
    ])
    expect(pushes.map((p) => p.message)).toEqual([
      { type: 'locate', requestId: outcome.answer.requestId },
    ])
  })

  test('a second viewer within 20 s joins without a second push', async () => {
    await ask()
    const second = await ask({ id: 'other', handle: 'other@parchment.test' }, 'open', clock + 5_000)
    expect(second).toMatchObject({ kind: 'answer', answer: { status: 'pending' } })
    expect(pushes).toHaveLength(1)
  })

  test('a fresh held location sends nothing', async () => {
    held = { updatedAt: new Date(clock - 10_000) }
    expect(await ask()).toMatchObject({ kind: 'answer', answer: { status: 'fresh' } })
    expect(pushes).toHaveLength(0)
  })
})

describe('look notifications', () => {
  test('sharers who did not ask are never notified', async () => {
    await ask()
    expect(pushes.filter((p) => p.message.type === 'look')).toHaveLength(0)
  })

  test('an open notifies the sharer with a generic, localised line and no names', async () => {
    notifyOnLook = true
    await ask()
    await Bun.sleep(0)
    const look = pushes.find((p) => p.message.type === 'look')!.message
    expect(look.alertBody).toBe('Un amigo ha consultado tu ubicación')
    expect(JSON.stringify(look)).not.toContain('viewer')
    expect(look.collapseId).toHaveLength(32)
  })

  test('the device can resolve who looked', async () => {
    notifyOnLook = true
    const outcome = await ask()
    if (outcome.kind !== 'answer') throw new Error()
    const resolved = await service.resolveRequest(
      outcome.answer.requestId!,
      'sharer-id',
      'ipad-session',
      clock + 1_000,
    )
    expect(resolved).toEqual({ kind: 'friend', viewers: [VIEWER.handle], look: true })
  })
})

describe('resolveRequest', () => {
  test('only the asked device resolves a plain request', async () => {
    const outcome = await ask()
    if (outcome.kind !== 'answer') throw new Error()
    const id = outcome.answer.requestId!
    expect(await service.resolveRequest(id, 'sharer-id', 'phone-session', clock + 1_000)).toEqual({
      kind: 'friend',
      viewers: [VIEWER.handle],
      look: false,
    })
    expect(await service.resolveRequest(id, 'sharer-id', 'ipad-session', clock + 1_000)).toBeNull()
    expect(await service.resolveRequest(id, 'viewer-id', 'phone-session', clock + 1_000)).toBeNull()
    expect(await service.resolveRequest(id, 'sharer-id', 'phone-session', clock + 61_000)).toBeNull()
  })
})

describe('locateDevice', () => {
  test('wakes one of the user\'s own devices, once a minute', async () => {
    expect((await service.locateDevice('sharer-id', 'phone', clock))?.status).toBe('requested')
    expect((await service.locateDevice('sharer-id', 'phone', clock + 10_000))?.status).toBe('throttled')
    expect(await service.locateDevice('sharer-id', 'missing', clock)).toBeNull()
  })
})
