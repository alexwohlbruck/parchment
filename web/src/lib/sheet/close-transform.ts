/** The Y translation, in px, of a computed `matrix(...)` or `matrix3d(...)` transform. */
export function translateYOf(transform: string): number | null {
  const match = transform.match(/matrix.*\((.+)\)/)
  if (!match) return null
  const values = match[1].split(', ')
  // For matrix3d, Y is at index 13; for matrix, Y is at index 5
  const yValue = transform.startsWith('matrix3d')
    ? parseFloat(values[13])
    : parseFloat(values[5])
  return isNaN(yValue) ? null : yValue
}
