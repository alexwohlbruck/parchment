import type { ErrorResponse } from '../../types/api-response.types'

/** An error body in the shared shape. `error` repeats `message` until every client reads `message`. */
export function apiError(message: string, code?: string): ErrorResponse {
  return { message, error: message, ...(code && { code }) }
}

/** An upstream service's JSON error body in the shared shape, keeping its other fields. */
export function fromUpstreamError(body: unknown, fallback: string): ErrorResponse & Record<string, unknown> {
  const fields = body && typeof body === 'object' ? (body as Record<string, unknown>) : {}
  const text = [fields.message, fields.error].find((value): value is string => typeof value === 'string')
  const code = typeof fields.code === 'string' ? fields.code : undefined
  return { ...fields, ...apiError(text ?? fallback, code) }
}
