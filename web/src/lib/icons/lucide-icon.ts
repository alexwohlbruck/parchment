import * as LucideIcons from 'lucide-vue-next'
import type { LucideIcon } from 'lucide-vue-next'

const NOT_ICONS = new Set(['Icon', 'createLucideIcon'])

/** Looks up a lucide icon by its stored name, with or without the `Icon` suffix. */
export function resolveLucideIcon(name: string | null | undefined): LucideIcon | null {
  if (!name) return null
  const key = name.endsWith('Icon') ? name : `${name}Icon`
  if (NOT_ICONS.has(key)) return null
  const icon = LucideIcons[key as keyof typeof LucideIcons]
  return typeof icon === 'function' ? (icon as LucideIcon) : null
}
