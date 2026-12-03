/**
 * Check if two strings are a fuzzy prefix match — one is a prefix of the other
 * and the length difference is small. Handles plurals in any language without
 * hardcoded suffix rules:
 *   "restaurants" ↔ "restaurant" (diff 1) ✓
 *   "bibliothèques" ↔ "bibliothèque" (diff 1) ✓
 *   "libraries" ↔ "library" — no prefix relation, but handled by _isFuzzyNearMatch
 *   "bojangles" ↔ "bar" (diff 6, ratio 0.33) ✗
 *
 * Also checks near-matches where the beginning is shared and only the
 * ending differs slightly (covers "-ies"/"-y", "-ção"/"-ções", etc.).
 */
export function isFuzzyNearMatch(a: string, b: string): boolean {
  const longer = a.length >= b.length ? a : b
  const shorter = a.length >= b.length ? b : a

  // Must be long enough to be meaningful (avoid matching "a" ↔ "abc")
  if (shorter.length < 3) return false

  // Ratio check: the shorter must be at least 70% of the longer
  if (shorter.length / longer.length < 0.7) return false

  // Simple prefix: one starts with the other, small diff
  if (longer.startsWith(shorter)) return true

  // Shared-prefix near match: both share a long common prefix and only
  // the tail differs. Covers "libraries"↔"library", "pharmacies"↔"pharmacy".
  // Require at least 70% of the shorter string to match at the start.
  const minShared = Math.ceil(shorter.length * 0.7)
  let shared = 0
  while (shared < shorter.length && shorter[shared] === longer[shared]) shared++
  return shared >= minShared
}
