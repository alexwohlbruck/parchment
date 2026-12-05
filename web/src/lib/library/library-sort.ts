export type SortOrder = 'asc' | 'desc'

export type LibrarySortField = 'name' | 'createdAt' | 'updatedAt'

export interface LibrarySortable {
  name?: string | null
  createdAt: string | Date
  updatedAt: string | Date
}

export type Comparator<T> = (a: T, b: T) => number

const time = (value: string | Date) => new Date(value).getTime()

export const LIBRARY_COMPARATORS: Record<LibrarySortField, Comparator<LibrarySortable>> = {
  name: (a, b) => (a.name || '').localeCompare(b.name || ''),
  createdAt: (a, b) => time(a.createdAt) - time(b.createdAt),
  updatedAt: (a, b) => time(a.updatedAt) - time(b.updatedAt),
}

export function sortItems<T>(items: readonly T[], compare: Comparator<T>, order: SortOrder): T[] {
  return [...items].sort((a, b) => (order === 'asc' ? compare(a, b) : -compare(a, b)))
}

/** Picking the current field flips its order; a new field starts A–Z for names, newest first otherwise. */
export function nextSort<F extends string>(
  current: { by: F; order: SortOrder },
  field: F,
): { by: F; order: SortOrder } {
  if (current.by === field) {
    return { by: field, order: current.order === 'asc' ? 'desc' : 'asc' }
  }
  return { by: field, order: field === 'name' ? 'asc' : 'desc' }
}
