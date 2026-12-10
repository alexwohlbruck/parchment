import type { RequestAnswer } from '@/types/devices.types'
import { LIVE_MAX_MS, REQUEST_FRESH_MS } from './friend-location'

/** Opening a friend asks for a fix unless the one shown is under a minute old. */
export function shouldRequest(lastFixAt: Date | null | undefined, now: number): boolean {
  return !lastFixAt || now - lastFixAt.getTime() >= REQUEST_FRESH_MS
}

/** An answer only means "Updating…" while it waits on a device. */
export function isWaiting(status: RequestAnswer['status']): boolean {
  return status === 'requested' || status === 'pending'
}

/**
 * "Updating…" shows from a waiting answer until a fix newer than the request
 * arrives or the request expires, whichever comes first.
 */
export function isUpdating(
  pending: Pick<RequestAnswer, 'requestedAt' | 'expiresAt'> | null,
  lastFixAt: Date | null | undefined,
  now: number,
): boolean {
  if (!pending) return false
  if (now >= Date.parse(pending.expiresAt)) return false
  return !lastFixAt || lastFixAt.getTime() < Date.parse(pending.requestedAt)
}

/** Live mode runs until 5 min pass without an interaction. */
export function isLiveActive(lastInteractionAt: number, now: number): boolean {
  return now - lastInteractionAt < LIVE_MAX_MS
}
