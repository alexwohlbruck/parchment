import { sign } from 'node:crypto'
import type { FcmConfig } from '../../config/push.config'
import { buildFcmMessage, type PushMessage } from '../../lib/push/push-payload'
import { classifyFcmResponse, type PushOutcome } from '../../lib/push/push-response'

const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging'
const DEFAULT_TOKEN_URI = 'https://oauth2.googleapis.com/token'
const REFRESH_BEFORE_EXPIRY_MS = 5 * 60_000
const REQUEST_TIMEOUT_MS = 10_000

export interface FcmResponse {
  outcome: PushOutcome
  retryAfter: string | null
}

export class FcmClient {
  private accessToken: { token: string; expiresAt: number } | null = null

  constructor(
    private readonly config: FcmConfig,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  invalidateAccessToken() {
    this.accessToken = null
  }

  async send(token: string, message: PushMessage): Promise<FcmResponse> {
    const res = await this.fetchImpl(
      `https://fcm.googleapis.com/v1/projects/${this.config.projectId}/messages:send`,
      {
        method: 'POST',
        headers: {
          authorization: `Bearer ${await this.bearer()}`,
          'content-type': 'application/json',
        },
        body: JSON.stringify({ message: buildFcmMessage(message, token) }),
        signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
      },
    )
    const body = res.ok ? null : await res.json().catch(() => null)
    return {
      outcome: classifyFcmResponse(res.status, body),
      retryAfter: res.headers.get('retry-after'),
    }
  }

  private async bearer(): Promise<string> {
    const now = Date.now()
    if (this.accessToken && this.accessToken.expiresAt - REFRESH_BEFORE_EXPIRY_MS > now) {
      return this.accessToken.token
    }
    const { client_email, private_key, token_uri = DEFAULT_TOKEN_URI } = this.config.serviceAccount
    const iat = Math.floor(now / 1000)
    const header = Buffer.from(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).toString('base64url')
    const claims = Buffer.from(
      JSON.stringify({ iss: client_email, scope: SCOPE, aud: token_uri, iat, exp: iat + 3600 }),
    ).toString('base64url')
    const signature = sign('sha256', Buffer.from(`${header}.${claims}`), private_key).toString(
      'base64url',
    )
    const res = await this.fetchImpl(token_uri, {
      method: 'POST',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
        assertion: `${header}.${claims}.${signature}`,
      }),
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    })
    if (!res.ok) throw new Error(`FCM token exchange failed: ${res.status}`)
    const { access_token, expires_in } = (await res.json()) as {
      access_token: string
      expires_in: number
    }
    this.accessToken = { token: access_token, expiresAt: now + expires_in * 1000 }
    return access_token
  }
}
