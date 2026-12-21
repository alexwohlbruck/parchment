import type { DeviceRow } from '../../schema/devices.schema'
import {
  LocationRequestTracker,
  ON_REQUEST_HOLD_MS,
  REQUEST_WINDOW_MS,
  type Decision,
  type InFlight,
} from '../../lib/location/location-request'
import { isShareActive } from '../../lib/location/location-share'
import { lookCollapseId } from '../../lib/push/push-payload'
import { translate } from '../../lib/i18n/translate'
import { detectLanguage } from '../../lib/i18n/languages'
import { logger } from '../../lib/logger'
import type {
  RequestAnswer,
  RequestReason,
  RequestStatus,
  ResolvedRequest,
} from '../../types/devices.types'
import { isFriend, findLocalUserIdByHandle } from '../friends/friendships.service'
import { isLocalHandle } from '../federation/federation.service'
import { deviceForSession, getDevice, listDevices, primaryDevice } from '../devices/devices.service'
import { canLocate, sendToDevice } from '../push/push.service'
import { pushTokensForDevice } from '../push/push-tokens.service'
import { socketsForUser } from '../realtime/registry.service'
import { emit } from '../realtime/emit'
import {
  clearStoredLocation,
  getEncryptedLocationForFriend,
  getLocationSharingConfigForFriend,
  getLocationSharingConfigs,
} from './location-e2ee.service'
import { getNotifyOnLook, heldOnRequestLocations } from './location-settings.service'
import { dueSweep } from '../system/due-sweep.service'

const tracker = new LocationRequestTracker()

export type FriendRequestOutcome =
  | { kind: 'not-found' }
  | { kind: 'viewer-limited'; retryAfter: number }
  | { kind: 'answer'; answer: RequestAnswer }

function answer(
  status: RequestStatus,
  at: number,
  extra: { requestId?: string; retryAfter?: number } = {},
): RequestAnswer {
  return {
    status,
    ...extra,
    requestedAt: new Date(at),
    expiresAt: new Date(at + REQUEST_WINDOW_MS),
  }
}

function isConnected(device: DeviceRow): boolean {
  return socketsForUser(device.userId).some((c) => c.sessionId === device.sessionId)
}

async function hasRoute(device: DeviceRow): Promise<boolean> {
  return isConnected(device) || (await canLocate(device))
}

function deliver(request: InFlight, device: DeviceRow) {
  emit.session('location:requested', { requestId: request.requestId }, device.userId, device.sessionId)
  void sendToDevice(device, { type: 'locate', requestId: request.requestId }).catch((err) =>
    logger.warn({ err: (err as Error).message, requestId: request.requestId }, 'Locate push failed'),
  )
}

/** Turn a tracker decision into an answer, sending the request when it says so. */
function settle(decision: Decision, device: DeviceRow, now: number): RequestAnswer {
  switch (decision.action) {
    case 'fresh':
      return answer('fresh', now)
    case 'throttled':
      return answer('throttled', now, { retryAfter: decision.retryAfter })
    case 'join':
      return answer('pending', decision.request.sentAt, { requestId: decision.request.requestId })
    case 'send':
      deliver(decision.request, device)
      return answer('requested', now, { requestId: decision.request.requestId })
    case 'viewer-limited':
      return answer('throttled', now, { retryAfter: decision.retryAfter })
  }
}

/**
 * Ask a friend's primary device for a fresh fix. Anything short of an
 * accepted local friend with an active share is `not-found`.
 */
export async function requestFriendLocation(
  viewer: { id: string; handle: string },
  friendHandle: string,
  reason: RequestReason,
  now = Date.now(),
): Promise<FriendRequestOutcome> {
  if (!isLocalHandle(friendHandle) || !(await isFriend(viewer.id, friendHandle))) {
    return { kind: 'not-found' }
  }
  const sharerUserId = await findLocalUserIdByHandle(friendHandle)
  if (!sharerUserId) return { kind: 'not-found' }
  const config = await getLocationSharingConfigForFriend(sharerUserId, viewer.handle)
  if (!config || !isShareActive(config, new Date(now))) return { kind: 'not-found' }

  const device = await primaryDevice(sharerUserId)
  if (!device || !(await hasRoute(device))) {
    return { kind: 'answer', answer: answer('unavailable', now) }
  }

  const held = await getEncryptedLocationForFriend(sharerUserId, viewer.handle)
  const decision = tracker.askFriend({
    viewerHandle: viewer.handle,
    sharerUserId,
    deviceId: device.id,
    heldAt: held?.updatedAt.getTime() ?? null,
    now,
  })
  if (decision.action === 'viewer-limited') {
    return { kind: 'viewer-limited', retryAfter: decision.retryAfter }
  }

  const result = settle(decision, device, now)
  if (result.status !== 'throttled' && (await getNotifyOnLook(sharerUserId))) {
    if (tracker.shouldNotifyLook(viewer.handle, sharerUserId, reason, now)) {
      const carrier =
        decision.action === 'send' || decision.action === 'join'
          ? decision.request
          : tracker.openLook(sharerUserId, device.id, viewer.handle, now)
      carrier.look = true
      void notifyLook(sharerUserId, viewer.handle, carrier.requestId)
    }
  }
  return { kind: 'answer', answer: result }
}

async function notifyLook(sharerUserId: string, viewerHandle: string, requestId: string) {
  const collapseId = lookCollapseId(viewerHandle, sharerUserId)
  for (const device of await listDevices(sharerUserId)) {
    const tokens = await pushTokensForDevice(device.userId, device.id)
    const alertToken = tokens.find((t) => t.kind === 'apns' || t.kind === 'fcm')
    if (!alertToken) continue
    const alertBody = translate(detectLanguage(undefined, alertToken.locale ?? undefined))(
      'push.lookGeneric',
    )
    await sendToDevice(device, { type: 'look', requestId, collapseId, alertBody }).catch(() => undefined)
  }
}

/** A request no viewer made: a new primary, or a share or setting turned on. */
export async function refreshPrimary(userId: string, now = Date.now()): Promise<void> {
  const shares = await getLocationSharingConfigs(userId, new Date(now))
  if (!shares.some((s) => isShareActive(s, new Date(now)))) return
  const device = await primaryDevice(userId)
  if (!device || !(await hasRoute(device))) return
  settle(tracker.askPrimary(userId, device.id, now), device, now)
}

/** Ask one of the user's own devices to report where it is. */
export async function locateDevice(
  userId: string,
  deviceId: string,
  now = Date.now(),
): Promise<RequestAnswer | null> {
  const device = await getDevice(userId, deviceId)
  if (!device) return null
  if (!(await hasRoute(device))) return answer('unavailable', now)
  return settle(tracker.askDevice(userId, device.id, now), device, now)
}

/** What a request asks of the calling device; null unless it is the one asked, or a look's sharer. */
export async function resolveRequest(
  requestId: string,
  userId: string,
  sessionId: string,
  now = Date.now(),
): Promise<ResolvedRequest | null> {
  const request = tracker.resolve(requestId, now)
  if (!request || request.sharerUserId !== userId) return null
  const device = await deviceForSession(sessionId)
  if (!device || device.userId !== userId) return null
  if (device.id !== request.deviceId && !request.look) return null
  return { kind: request.kind, viewers: [...request.viewers], look: request.look }
}

/** Whether an on-request sharer's item for this viewer answers an open request. */
export function admitsOnRequestAnswer(
  sharerUserId: string,
  viewerHandle: string,
  requestId: string | undefined,
  now = Date.now(),
): boolean {
  return !!requestId && tracker.admits(sharerUserId, viewerHandle, requestId, now)
}

/** Tell the user's sessions their shares changed, and nudge the primary if it's asleep. */
export async function notifySharesChanged(userId: string): Promise<void> {
  emit.user('location-share:changed', {}, userId)
  const device = await primaryDevice(userId)
  if (!device || isConnected(device)) return
  await sendToDevice(device, { type: 'shares' }).catch(() => undefined)
  await refreshPrimary(userId)
}

/** Drop locations answered for on-request sharers 5 min after the viewer last asked. */
export async function sweepOnRequestHolds(now = Date.now()): Promise<{ removed: number; next: Date | null }> {
  let removed = 0
  let next: number | null = null
  for (const row of await heldOnRequestLocations()) {
    const lastAsked = tracker.lastAsked(row.userId, row.forFriendHandle)
    const releaseAt = Math.max(lastAsked ?? 0, row.updatedAt.getTime()) + ON_REQUEST_HOLD_MS
    if (now < releaseAt) {
      next = next === null ? releaseAt : Math.min(next, releaseAt)
      continue
    }
    await clearStoredLocation(row.userId, row.forFriendHandle)
    removed++
  }
  return { removed, next: next === null ? null : new Date(next) }
}

export const onRequestHoldSweep = dueSweep({
  name: 'On-request hold sweep',
  run: async (now) => (await sweepOnRequestHolds(now.getTime())).next,
})

export function startOnRequestHoldSweep(): void {
  if (process.env.NODE_ENV === 'test') return
  onRequestHoldSweep.start()
}
