/**
 * Deal chip items into two rows, alternating, so the row order matches the
 * column-major fill this layout used to get from the grid — the leading items
 * stay leading across both rows rather than the second row starting halfway
 * down the list.
 */
export function chipRows<T>(items: T[]): T[][] {
  if (items.length <= 2) return [items]
  const rows: T[][] = [[], []]
  items.forEach((item, i) => rows[i % 2].push(item))
  return rows
}
