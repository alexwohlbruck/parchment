import { randomUUID } from 'node:crypto'
import { RateLimiter } from '../http/rate-limiter'

const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

/** A held location younger than this answers `fresh`. */
export const REQUEST_FRESH_MS = MINUTE
/** Viewers asking within this window join the request already in flight. */
export const REQUEST_WINDOW_MS = 20_000
/** How long a request id still resolves and still admits on-request answers. */
export const REQUEST_ANSWER_MS = MINUTE
export const PAIR_INTERVAL_MS = 30_000
export const VIEWER_HOURLY_LIMIT = 60
export const SHARER_HOURLY_LIMIT = 30
export const SHARER_DAILY_LIMIT = 120
export const LOOK_COALESCE_MS = 15 * MINUTE
/** A `live` request with no `open` in this window counts as an `open`. */
export const LIVE_OPEN_WINDOW_MS = 5 * MINUTE
/** An on-request sharer's answered location is held this long after the viewer's last request. */
export const ON_REQUEST_HOLD_MS = 5 * MINUTE
export const DEVICE_LOCATE_INTERVAL_MS = MINUTE
export const DEVICE_LOCATE_HOURLY_LIMIT = 20

export interface InFlight {
  requestId: string
  kind: 'friend' | 'device'
  sharerUserId: string
  deviceId: string
  sentAt: number
  viewers: Set<string>
  look: boolean
}

export type Decision =
  | { action: 'viewer-limited'; retryAfter: number }
  | { action: 'fresh' }
  | { action: 'join'; request: InFlight }
  | { action: 'throttled'; retryAfter: number }
  | { action: 'send'; request: InFlight }

export interface FriendAsk {
  viewerHandle: string
  sharerUserId: string
  deviceId: string
  /** When the location held for this viewer was stored, if any. */
  heldAt: number | null
  now: number
}

/**
 * Requests, limits and look coalescing, in memory only. Every key expires
 * within a day; nothing here is persisted or logged.
 */
export class LocationRequestTracker {
  private requests = new Map<string, InFlight>()
  private latestBySharer = new Map<string, InFlight>()
  private pairSentAt = new Map<string, { at: number; request: InFlight }>()
  private lastAskAt = new Map<string, number>()
  private lastOpenAt = new Map<string, number>()
  private lastLookAt = new Map<string, number>()
  private viewerHourly = new RateLimiter(VIEWER_HOURLY_LIMIT, HOUR)
  private sharerHourly = new RateLimiter(SHARER_HOURLY_LIMIT, HOUR)
  private sharerDaily = new RateLimiter(SHARER_DAILY_LIMIT, DAY)
  private deviceMinute = new RateLimiter(1, DEVICE_LOCATE_INTERVAL_MS)
  private deviceHourly = new RateLimiter(DEVICE_LOCATE_HOURLY_LIMIT, HOUR)
  private nextSweep = 0

  askFriend({ viewerHandle, sharerUserId, deviceId, heldAt, now }: FriendAsk): Decision {
    this.sweep(now)
    const viewerRetry = this.viewerHourly.hit(viewerHandle, now)
    if (viewerRetry) return { action: 'viewer-limited', retryAfter: viewerRetry }

    const pair = pairKey(sharerUserId, viewerHandle)
    this.lastAskAt.set(pair, now)

    if (heldAt !== null && now - heldAt < REQUEST_FRESH_MS) return { action: 'fresh' }

    const inFlight = this.inFlightFor(sharerUserId, deviceId, now)
    if (inFlight) {
      inFlight.viewers.add(viewerHandle)
      return { action: 'join', request: inFlight }
    }

    const lastPush = this.pairSentAt.get(pair)
    if (lastPush && now - lastPush.at < PAIR_INTERVAL_MS) {
      if (heldAt !== null && heldAt >= lastPush.at) return { action: 'fresh' }
      return { action: 'join', request: lastPush.request }
    }

    const sharerRetry = this.hitSharer(sharerUserId, now)
    if (sharerRetry) return { action: 'throttled', retryAfter: sharerRetry }

    const request = this.open('friend', sharerUserId, deviceId, now, [viewerHandle])
    this.pairSentAt.set(pair, { at: now, request })
    return { action: 'send', request }
  }

  /** A request no viewer asked for: a new primary, a share turned on. Sharer limits only. */
  askPrimary(sharerUserId: string, deviceId: string, now: number): Decision {
    this.sweep(now)
    const inFlight = this.inFlightFor(sharerUserId, deviceId, now)
    if (inFlight) return { action: 'join', request: inFlight }
    const retry = this.hitSharer(sharerUserId, now)
    if (retry) return { action: 'throttled', retryAfter: retry }
    return { action: 'send', request: this.open('friend', sharerUserId, deviceId, now, []) }
  }

  askDevice(userId: string, deviceId: string, now: number): Decision {
    this.sweep(now)
    const perDevice = this.deviceMinute.hit(`${userId}:${deviceId}`, now)
    if (perDevice) return { action: 'throttled', retryAfter: perDevice }
    const perUser = this.deviceHourly.hit(userId, now)
    if (perUser) return { action: 'throttled', retryAfter: perUser }
    return { action: 'send', request: this.open('device', userId, deviceId, now, []) }
  }

  /** A look on a sharer when no request is in flight to carry it (the viewer's copy was fresh). */
  openLook(sharerUserId: string, deviceId: string, viewerHandle: string, now: number): InFlight {
    const request = this.open('friend', sharerUserId, deviceId, now, [viewerHandle], false)
    request.look = true
    return request
  }

  /**
   * Whether this ask should notify an on-request sharer. An `open` does; a
   * `live` does only when the viewer made no `open` recently. Within the
   * coalescing window nothing alerts again.
   */
  shouldNotifyLook(
    viewerHandle: string,
    sharerUserId: string,
    reason: 'open' | 'live',
    now: number,
  ): boolean {
    const pair = pairKey(sharerUserId, viewerHandle)
    const lastOpen = this.lastOpenAt.get(pair)
    const countsAsOpen =
      reason === 'open' || lastOpen === undefined || now - lastOpen >= LIVE_OPEN_WINDOW_MS
    if (!countsAsOpen) return false
    this.lastOpenAt.set(pair, now)

    const lastLook = this.lastLookAt.get(pair)
    if (lastLook !== undefined && now - lastLook < LOOK_COALESCE_MS) return false
    this.lastLookAt.set(pair, now)
    return true
  }

  resolve(requestId: string, now: number): InFlight | null {
    const request = this.requests.get(requestId)
    if (!request || now - request.sentAt >= REQUEST_ANSWER_MS) return null
    return request
  }

  /** Whether an on-request sharer may store a location for this viewer under `requestId`. */
  admits(sharerUserId: string, viewerHandle: string, requestId: string, now: number): boolean {
    const request = this.resolve(requestId, now)
    return (
      request?.kind === 'friend' &&
      request.sharerUserId === sharerUserId &&
      request.viewers.has(viewerHandle)
    )
  }

  /** When this viewer last asked for this sharer, or null if not within the day. */
  lastAsked(sharerUserId: string, viewerHandle: string): number | null {
    return this.lastAskAt.get(pairKey(sharerUserId, viewerHandle)) ?? null
  }

  private inFlightFor(sharerUserId: string, deviceId: string, now: number): InFlight | null {
    const latest = this.latestBySharer.get(sharerUserId)
    if (!latest || latest.deviceId !== deviceId) return null
    return now - latest.sentAt < REQUEST_WINDOW_MS ? latest : null
  }

  private hitSharer(sharerUserId: string, now: number): number {
    const hourly = this.sharerHourly.hit(sharerUserId, now)
    const daily = this.sharerDaily.hit(sharerUserId, now)
    return Math.max(hourly, daily)
  }

  private open(
    kind: InFlight['kind'],
    sharerUserId: string,
    deviceId: string,
    now: number,
    viewers: string[],
    inFlight = true,
  ): InFlight {
    const request: InFlight = {
      requestId: randomUUID(),
      kind,
      sharerUserId,
      deviceId,
      sentAt: now,
      viewers: new Set(viewers),
      look: false,
    }
    this.requests.set(request.requestId, request)
    if (kind === 'friend' && inFlight) this.latestBySharer.set(sharerUserId, request)
    return request
  }

  private sweep(now: number) {
    if (now < this.nextSweep) return
    this.nextSweep = now + MINUTE
    for (const [id, request] of this.requests) {
      if (now - request.sentAt >= REQUEST_ANSWER_MS) this.requests.delete(id)
    }
    for (const [sharer, request] of this.latestBySharer) {
      if (now - request.sentAt >= REQUEST_ANSWER_MS) this.latestBySharer.delete(sharer)
    }
    for (const [pair, sent] of this.pairSentAt) {
      if (now - sent.at >= PAIR_INTERVAL_MS) this.pairSentAt.delete(pair)
    }
    dropOlderThan(this.lastAskAt, now - DAY)
    dropOlderThan(this.lastOpenAt, now - LIVE_OPEN_WINDOW_MS)
    dropOlderThan(this.lastLookAt, now - LOOK_COALESCE_MS)
  }
}

function pairKey(sharerUserId: string, viewerHandle: string) {
  return `${sharerUserId}\u0000${viewerHandle}`
}

function dropOlderThan(map: Map<string, number>, cutoff: number) {
  for (const [key, at] of map) if (at < cutoff) map.delete(key)
}

