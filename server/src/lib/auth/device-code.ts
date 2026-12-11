import { randomInt } from 'node:crypto'

/** No 0/O or 1/I/L, so a code read off a watch face can't be misread. */
export const USER_CODE_ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'
export const USER_CODE_LENGTH = 6

export const DEVICE_CODE_TTL_SECONDS = 600
export const DEVICE_CODE_POLL_SECONDS = 5
/** Absorbs network jitter so a client polling on schedule is never told to slow down. */
const POLL_GRACE_MS = 500

export type DeviceCodeStatus = 'pending' | 'approved' | 'denied'

export type DeviceCodePoll = 'approved' | 'authorization_pending' | 'slow_down' | 'expired' | 'denied'

export function generateUserCode(): string {
  let code = ''
  for (let i = 0; i < USER_CODE_LENGTH; i++) {
    code += USER_CODE_ALPHABET[randomInt(USER_CODE_ALPHABET.length)]
  }
  return code
}

/** Accepts the code as people type it (`abc-def`, `ABC DEF`); null when it can't be one. */
export function normalizeUserCode(input: string): string | null {
  const code = input.replace(/[\s-]/g, '').toUpperCase()
  if (code.length !== USER_CODE_LENGTH) return null
  return [...code].every((char) => USER_CODE_ALPHABET.includes(char)) ? code : null
}

/** What a watch polling with this code is told. */
export function pollOutcome(
  row: { status: DeviceCodeStatus; expiresAt: Date; lastPolledAt: Date | null },
  now: Date,
): DeviceCodePoll {
  if (row.expiresAt <= now) return 'expired'
  if (row.status === 'denied') return 'denied'
  if (row.status === 'approved') return 'approved'
  const sinceLastPoll = row.lastPolledAt ? now.getTime() - row.lastPolledAt.getTime() : Infinity
  return sinceLastPoll < DEVICE_CODE_POLL_SECONDS * 1000 - POLL_GRACE_MS ? 'slow_down' : 'authorization_pending'
}
