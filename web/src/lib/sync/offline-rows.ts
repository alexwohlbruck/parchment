import { isOfflineId } from './offline-id'

interface Row {
  id: string
}

/** A fresh server list, with the rows created offline that it does not have yet kept in front. */
export function keepOfflineRows<T extends Row>(current: readonly T[], next: readonly T[]): T[] {
  const pending = current.filter(row => isOfflineId(row.id) && !next.some(n => n.id === row.id))
  return [...pending, ...next]
}

/** Swap an offline-created row for the server's version, dropping any copy of it a replayed create already added. */
export function replaceOfflineRow<T extends Row>(rows: readonly T[], oldId: string, row: T): T[] {
  const rest = rows.filter(r => r.id !== row.id)
  const index = rest.findIndex(r => r.id === oldId)
  if (index === -1) return [row, ...rest]
  rest[index] = row
  return rest
}
