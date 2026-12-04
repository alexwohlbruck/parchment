/** A plain-JSON copy, which also strips reactive proxies. */
export function plainClone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value))
}
