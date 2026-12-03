import type { TagChange } from '@/types/quick-edit.types'

export function tagDiff(
  from: Record<string, string>,
  to: Record<string, string>,
): TagChange[] {
  const keys = [...new Set([...Object.keys(from), ...Object.keys(to)])].sort()
  return keys
    .filter((key) => from[key] !== to[key])
    .map((key) => ({ key, from: from[key] ?? null, to: to[key] ?? null }))
}
