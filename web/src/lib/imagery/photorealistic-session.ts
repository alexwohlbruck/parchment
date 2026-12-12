/** Answers that won't change by asking again: no session, no permission, the day's budget spent, or no Google key. */
const REFUSALS = new Set([401, 403, 429, 501])

export const isPhotorealisticRefusal = (status: number) => REFUSALS.has(status)

/**
 * Google's session, which only the root's links carry. The first one seen is
 * added to every later request that lacks it.
 */
export class PhotorealisticSession {
  private session: string | null = null

  sign(url: string): string {
    const target = new URL(url)
    const own = target.searchParams.get('session')
    if (own) this.session ??= own
    else if (this.session) target.searchParams.set('session', this.session)
    return target.toString()
  }
}
