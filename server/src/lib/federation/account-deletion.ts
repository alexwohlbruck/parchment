import { parseHandle } from './handle'

export const ACCOUNT_DELETED_PATH = '/federation/account-deleted'

export const NOTICE_MAX_ATTEMPTS = 20
const NOTICE_BASE_DELAY_MS = 60_000
const NOTICE_MAX_DELAY_MS = 12 * 60 * 60_000

/** Distinct peer domains among `handles`, excluding our own. */
export function remotePeerDomains(handles: Iterable<string>, localDomain: string): string[] {
  const local = localDomain.toLowerCase()
  const domains = new Set<string>()
  for (const handle of handles) {
    const domain = parseHandle(handle)?.domain.toLowerCase()
    if (domain && domain !== local) domains.add(domain)
  }
  return [...domains].sort()
}

/** Delay before the next attempt after `attempts` failures, or null to give up. */
export function noticeRetryDelayMs(attempts: number): number | null {
  if (attempts >= NOTICE_MAX_ATTEMPTS) return null
  return Math.min(NOTICE_BASE_DELAY_MS * 2 ** (attempts - 1), NOTICE_MAX_DELAY_MS)
}

/** A server may only announce the deletion of handles it hosts. */
export function isHostedBy(handle: string, senderServerId: string): boolean {
  const domain = parseHandle(handle)?.domain
  return !!domain && domain.toLowerCase() === senderServerId.toLowerCase()
}
