export const REDACTED = '[redacted]'

/** Lowercased names whose values never reach a log line or a trace. */
const SENSITIVE_KEYS = new Set([
  'authorization', 'cookie', 'set-cookie', 'sessionid', 'session_id',
  'key', 'code', 'state', 'ticket', 'sig', 'otp',
  'code_challenge', 'code_verifier', 'credential', 'credentials',
  // Per-request integration credentials are user-e2ee material.
  'x-integration-endpoint', 'x-integration-token',
  'integrationcredentials', 'integration_credentials',
])

const SENSITIVE_FRAGMENTS = ['token', 'secret', 'password', 'signature', 'apikey', 'privatekey']

export function isSensitiveKey(key: string): boolean {
  const lower = key.toLowerCase()
  if (SENSITIVE_KEYS.has(lower)) return true
  const compact = lower.replace(/[-_]/g, '')
  return SENSITIVE_FRAGMENTS.some((fragment) => compact.includes(fragment))
}

export function redactSensitiveKeys(obj: unknown, depth = 0): unknown {
  if (depth > 5 || obj === null || typeof obj !== 'object') return obj
  if (Array.isArray(obj)) return obj.map((item) => redactSensitiveKeys(item, depth + 1))
  const result: Record<string, unknown> = {}
  for (const [key, value] of Object.entries(obj as Record<string, unknown>)) {
    result[key] = isSensitiveKey(key) ? REDACTED : redactSensitiveKeys(value, depth + 1)
  }
  return result
}

export function redactedQuery(params: URLSearchParams): Record<string, string> {
  const query: Record<string, string> = {}
  params.forEach((value, key) => {
    query[key] = isSensitiveKey(key) ? REDACTED : value
  })
  return query
}

/** Which fields failed validation and why, never the values sent: a validation message quotes the whole body. */
export function validationSummary(errors: { path?: string; summary?: string }[]): string {
  return errors.map((error) => `${error.path || '/'}: ${error.summary ?? 'invalid'}`).join('; ')
}

/** The URL with every sensitive query value replaced; unparseable input is dropped whole. */
export function redactUrl(input: string | URL): string {
  let url: URL
  try {
    url = new URL(input.toString())
  } catch {
    return REDACTED
  }
  url.username = ''
  url.password = ''
  for (const key of new Set(url.searchParams.keys())) {
    if (isSensitiveKey(key)) url.searchParams.set(key, REDACTED)
  }
  return url.toString()
}
