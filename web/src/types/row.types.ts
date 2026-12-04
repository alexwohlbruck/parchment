import type { Serialized } from '@server/types/wire.types'

type NullableKeys<T> = { [K in keyof T]-?: null extends T[K] ? K : never }[keyof T]

/**
 * A server row as the client holds it. The server always sends every column;
 * rows the client builds itself (offline saves, decrypted or bundled records)
 * may leave out the nullable ones and those named in `Omittable`.
 */
export type ClientRow<Row, Omittable extends keyof Row = never> = Serialized<
  Omit<Row, NullableKeys<Row> | Omittable> &
    Partial<Pick<Row, NullableKeys<Row> | Omittable>>
>
