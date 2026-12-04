/** The name of the row with this id, or the id itself when the list does not have it. */
export function nameById(rows: readonly { id: string; name: string }[], value: unknown): string {
  return rows.find(row => row.id === String(value))?.name ?? String(value)
}
