/** Building blocks for the documentation-only response schemas in each module's `*.schemas.ts`. */

import { t, type TSchema } from 'elysia'
import type { Serialized } from '../types/wire.types'

type Same<A, B> = [A] extends [B] ? ([B] extends [A] ? true : false) : false
/** True when a schema's static type is exactly `Wire` as it arrives over JSON. */
export type InSync<Schema extends TSchema, Wire> = Same<Schema['static'], Serialized<Wire>>
/** Fails to compile unless its argument is `true`; pair with `InSync`. */
export const inSync = <_ extends true>() => undefined

export const nullable = <S extends TSchema>(schema: S) => t.Union([schema, t.Null()])
export const literals = <const V extends readonly string[]>(values: V) =>
  t.Unsafe<V[number]>(t.Union(values.map((value) => t.Literal(value))))
export const timestamp = (description?: string) => t.String({ format: 'date-time', description })
