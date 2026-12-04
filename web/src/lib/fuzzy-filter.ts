import fuzzysort from 'fuzzysort'

/**
 * A generic fuzzy search filter function that can work with any array of objects
 * @param items Array of objects to filter
 * @param term Search term to filter by
 * @param options Configuration options for filtering
 * @param options.keys Object keys to search within
 * @param options.preserveOrder Whether to preserve the original order of items (default: false)
 * @param options.threshold Score threshold for results (default: 0)
 * @returns Filtered array of objects
 */
export function fuzzyFilter<T>(
  items: T[],
  term: string,
  options: {
    keys?: (keyof T | string)[]
    preserveOrder?: boolean
    threshold?: number
  } = {},
): T[] {
  const { keys = [], preserveOrder = false, threshold = 0 } = options

  if (!term) return items

  const results = fuzzysort.go(term, items, {
    keys: keys as string[],
    threshold: threshold,
  })

  if (preserveOrder) {
    const matchedItemsSet = new Set(results.map(result => result.obj))
    return items.filter(item => matchedItemsSet.has(item))
  }

  return results.map(result => result.obj)
}

/**
 * Pass-through filter that doesn't filter the array
 * Useful when you want to use a consistent API but delegate filtering to another source
 * @param items Array of items
 * @param term Search term (unused)
 * @returns The original array unmodified
 */
export function noFilter<T>(items: T[], term: string): T[] {
  return items
}
