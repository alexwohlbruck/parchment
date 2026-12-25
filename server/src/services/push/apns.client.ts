import { connect, type ClientHttp2Session } from 'node:http2'
import { sign } from 'node:crypto'
import type { ApnsConfig } from '../../config/push.config'
import type { DevicePlatform, PushEnvironment } from '../../types/devices.types'
import { apnsBundleIdFor, buildApnsRequest, type PushMessage } from '../../lib/push/push-payload'
import { classifyApnsResponse, type PushOutcome } from '../../lib/push/push-response'

const HOSTS: Record<PushEnvironment, string> = {
  production: 'https://api.push.apple.com',
  sandbox: 'https://api.sandbox.push.apple.com',
}

// APNs refuses a JWT over an hour old and throttles refreshes under 20 min apart.
const JWT_LIFETIME_MS = 50 * 60_000
const REQUEST_TIMEOUT_MS = 10_000

function base64url(input: Buffer | string) {
  return Buffer.from(input).toString('base64url')
}

export function signApnsJwt(config: ApnsConfig, now = Date.now()): string {
  const header = base64url(JSON.stringify({ alg: 'ES256', kid: config.keyId }))
  const claims = base64url(JSON.stringify({ iss: config.teamId, iat: Math.floor(now / 1000) }))
  const signature = sign('sha256', Buffer.from(`${header}.${claims}`), {
    key: config.privateKey,
    dsaEncoding: 'ieee-p1363',
  })
  return `${header}.${claims}.${base64url(signature)}`
}

export interface ApnsResponse {
  outcome: PushOutcome
  retryAfter: string | null
}

export class ApnsClient {
  private jwt: { token: string; issuedAt: number } | null = null
  private sessions = new Map<PushEnvironment, ClientHttp2Session>()

  constructor(private readonly config: ApnsConfig) {}

  invalidateJwt() {
    this.jwt = null
  }

  async send(
    token: string,
    environment: PushEnvironment,
    message: PushMessage,
    platform: DevicePlatform = 'ios',
  ): Promise<ApnsResponse> {
    const { headers, body } = buildApnsRequest(message, apnsBundleIdFor(platform, this.config.bundleId))
    const session = this.session(environment)
    return new Promise((resolve) => {
      const stream = session.request({
        ':method': 'POST',
        ':path': `/3/device/${token}`,
        authorization: `bearer ${this.bearer()}`,
        'content-type': 'application/json',
        ...headers,
      })
      let status = 0
      let retryAfter: string | null = null
      let raw = ''
      stream.setTimeout(REQUEST_TIMEOUT_MS, () => stream.close())
      stream.on('response', (h) => {
        status = Number(h[':status'])
        retryAfter = (h['retry-after'] as string | undefined) ?? null
      })
      stream.setEncoding('utf8')
      stream.on('data', (chunk) => (raw += chunk))
      stream.on('close', () => {
        let reason: string | undefined
        try {
          reason = raw ? (JSON.parse(raw) as { reason?: string }).reason : undefined
        } catch {
          reason = undefined
        }
        resolve({ outcome: status ? classifyApnsResponse(status, reason) : 'retry', retryAfter })
      })
      stream.on('error', () => undefined)
      stream.end(JSON.stringify(body))
    })
  }

  private bearer(): string {
    const now = Date.now()
    if (!this.jwt || now - this.jwt.issuedAt > JWT_LIFETIME_MS) {
      this.jwt = { token: signApnsJwt(this.config, now), issuedAt: now }
    }
    return this.jwt.token
  }

  private session(environment: PushEnvironment): ClientHttp2Session {
    const existing = this.sessions.get(environment)
    if (existing && !existing.closed && !existing.destroyed) return existing
    const session = connect(HOSTS[environment])
    session.on('error', () => this.sessions.delete(environment))
    session.on('close', () => this.sessions.delete(environment))
    session.unref()
    this.sessions.set(environment, session)
    return session
  }
}
