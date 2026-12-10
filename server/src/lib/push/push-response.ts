export type PushOutcome = 'sent' | 'invalid-token' | 'retry' | 'reauth' | 'failed'

const DEAD_APNS_REASONS = new Set(['BadDeviceToken', 'DeviceTokenNotForTopic', 'Unregistered'])

export function classifyApnsResponse(status: number, reason?: string): PushOutcome {
  if (status === 200) return 'sent'
  if (status === 410) return 'invalid-token'
  if (status === 400 && reason && DEAD_APNS_REASONS.has(reason)) return 'invalid-token'
  if (status === 403 && reason === 'ExpiredProviderToken') return 'reauth'
  if (status === 429 || status >= 500) return 'retry'
  return 'failed'
}

interface FcmError {
  error?: {
    status?: string
    details?: Array<{ errorCode?: string; fieldViolations?: Array<{ field?: string }> }>
  }
}

export function classifyFcmResponse(status: number, body: unknown): PushOutcome {
  if (status === 200) return 'sent'
  const error = (body as FcmError | null)?.error
  const codes = error?.details?.map((d) => d.errorCode) ?? []
  if (status === 404 || codes.includes('UNREGISTERED')) return 'invalid-token'
  if (status === 400) {
    const namesToken = error?.details?.some((d) =>
      d.fieldViolations?.some((v) => v.field?.includes('token')),
    )
    return namesToken ? 'invalid-token' : 'failed'
  }
  if (status === 401) return 'reauth'
  if (status === 429 || status === 503 || status >= 500) return 'retry'
  return 'failed'
}

/** Milliseconds to wait before the single retry: `Retry-After` when sane, else 1 s. */
export function retryDelayMs(retryAfter: string | null | undefined): number {
  const seconds = Number(retryAfter)
  if (!Number.isFinite(seconds) || seconds <= 0) return 1_000
  return Math.min(seconds, 5) * 1_000
}
