/**
 * Position of each collection in the picker: the last one saved to first, the
 * rest most recently updated first.
 */
export function collectionPickerOrder(
  collections: { id: string; updatedAt: string | Date }[],
  lastSavedId: string | null | undefined,
): Map<string, number> {
  const ordered = collections.slice().sort((a, b) => {
    // Pin the last-saved collection to the top — it's the most likely
    // target on first save and matches the badge in the trigger.
    if (a.id === lastSavedId) return -1
    if (b.id === lastSavedId) return 1
    return new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime()
  })
  return new Map(ordered.map((c, i) => [c.id, i]))
}
