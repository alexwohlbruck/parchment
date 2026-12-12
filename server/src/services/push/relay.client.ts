import type { DevicePlatform, PushEnvironment, PushTokenKind } from '../../types/devices.types'
import type { PushMessage } from '../../lib/push/push-payload'
import type { PushOutcome } from '../../lib/push/push-response'

const REQUEST_TIMEOUT_MS = 10_000
const OUTCOMES = new Set<PushOutcome>(['sent', 'invalid-token', 'retry', 'failed'])

/**
 * Hands a push to the hosted relay, which holds the app's APNs key and
 * Firebase account. It learns the token, the timing and the request id only.
 */
export class RelayClient {
  constructor(
    private readonly baseUrl: string,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  async send(
    kind: PushTokenKind,
    token: string,
    environment: PushEnvironment | null,
    message: PushMessage,
    platform: DevicePlatform,
  ): Promise<{ outcome: PushOutcome; retryAfter: string | null }> {
    const res = await this.fetchImpl(`${this.baseUrl}/push/relay`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ kind, token, environment, message, platform }),
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    })
    const retryAfter = res.headers.get('retry-after')
    if (res.status === 429 || res.status >= 500) return { outcome: 'retry', retryAfter }
    if (!res.ok) return { outcome: 'failed', retryAfter }
    const { outcome } = (await res.json().catch(() => ({}))) as { outcome?: PushOutcome }
    return { outcome: outcome && OUTCOMES.has(outcome) ? outcome : 'failed', retryAfter }
  }
}
