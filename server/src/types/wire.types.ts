/** `T` as it arrives over JSON: every `Date`, at any depth, is an ISO string. Tuples stay tuples. */
export type Serialized<T> = T extends Date
  ? string
  : T extends object
    ? { [K in keyof T]: Serialized<T[K]> }
    : T
