import { sql, type AnyColumn } from 'drizzle-orm'

// Re-archiving keeps the original timestamp.
export function archivedAtValue(column: AnyColumn, archived: boolean) {
  return archived ? sql`coalesce(${column}, now())` : null
}
