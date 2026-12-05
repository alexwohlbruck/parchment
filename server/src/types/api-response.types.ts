import { t, type TSchema } from 'elysia'

/** Every error response: `message` for people, `code` for programs, `error` mirroring `message` for clients built before it. */
export const ErrorResponseSchema = t.Object({
  message: t.String(),
  code: t.Optional(t.String({ description: 'A stable machine-readable reason, where the route has one.' })),
  error: t.Optional(t.String({ description: 'Deprecated: the same text as `message`. Read `message`.', deprecated: true })),
})

export type ErrorResponse = typeof ErrorResponseSchema.static

/** A documented JSON response for a route's `detail.responses`. Documentation only: nothing validates against it. */
export function jsonResponse(schema: TSchema, description: string) {
  return { description, content: { 'application/json': { schema } } }
}

/** The documented 204 every mutation without a body answers with. */
export const NO_CONTENT = { description: 'Done; no body' } as const

/** A JSON object stored or forwarded as sent, whose keys the server does not interpret. */
export const jsonObject = (description: string) => t.Record(t.String(), t.Unknown(), { description })
