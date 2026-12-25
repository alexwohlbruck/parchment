/** Answers that won't change by asking again: no session, no permission, the day's budget spent, or no Google key. */
const REFUSALS = new Set([401, 403, 429, 501])
/** Google's answer to a tile request whose session has expired, among other bad arguments. */
const EXPIRED = 400
/** Fewest milliseconds between root requests, each of which Google bills. */
export const RENEW_INTERVAL_MS = 10 * 60 * 1000

export const isPhotorealisticRefusal = (status: number) => REFUSALS.has(status)

export type PhotorealisticVerdict = 'keep' | 'retry' | 'renew' | 'refuse'

export interface PhotorealisticAttempt {
  status: number
  /** The session the request carried, if any. */
  sentSession: string | null
  /** The session requests carry now, which a renewal may have replaced since this one was sent. */
  session: string | null
  renewing: boolean
  renewedAt: number | null
  now: number
}

/**
 * What to do with a tile response: keep it, send it again with the current
 * session, fetch a fresh session first, or stop asking.
 */
export function photorealisticVerdict(attempt: PhotorealisticAttempt): PhotorealisticVerdict {
  const { status, sentSession, session, renewing, renewedAt, now } = attempt
  if (isPhotorealisticRefusal(status)) return 'refuse'
  if (status !== EXPIRED || !sentSession) return 'keep'
  if (renewing || sentSession !== session) return 'retry'
  if (renewedAt !== null && now - renewedAt < RENEW_INTERVAL_MS) return 'keep'
  return 'renew'
}

/** The session in a root tileset's content links. */
export function sessionOf(tileset: unknown): string | null {
  const pending: unknown[] = [(tileset as { root?: unknown })?.root]
  while (pending.length) {
    const tile = pending.pop() as { content?: { uri?: string }; children?: unknown[] } | undefined
    if (!tile || typeof tile !== 'object') continue
    const uri = tile.content?.uri
    const session = uri ? new URL(uri, 'https://tile.invalid/').searchParams.get('session') : null
    if (session) return session
    pending.push(...(tile.children ?? []))
  }
  return null
}

/**
 * Google's session, which only the root's links carry. The first one seen is
 * added to every later request that lacks it; a renewed one replaces whatever
 * a request carries, since older links still name the expired session.
 */
export class PhotorealisticSession {
  private session: string | null = null
  private renewed = false

  get current() {
    return this.session
  }

  sign(url: string): string {
    const target = new URL(url)
    const own = target.searchParams.get('session')
    if (own && !this.renewed) this.session ??= own
    else if (this.session) target.searchParams.set('session', this.session)
    return target.toString()
  }

  renew(session: string) {
    this.session = session
    this.renewed = true
  }
}
