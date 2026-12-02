import type { Collection } from '@/types/library.types'
import type { IconBadge } from '@/types/app.types'
import type { ThemeColor } from '@/lib/utils'

export interface CollectionIcon {
  icon?: string
  iconPack: 'lucide' | 'maki'
  color: ThemeColor
}

/** `ItemIcon` props for a collection; a locked one shows a lock, not its own icon. */
export function collectionIcon(collection: Collection): CollectionIcon {
  if (collection.locked) {
    return { icon: 'Lock', iconPack: 'lucide', color: 'parchment' }
  }
  return {
    icon: collection.icon ?? undefined,
    iconPack: collection.iconPack ?? 'lucide',
    color: (collection.iconColor as ThemeColor | undefined) ?? 'cobalt',
  }
}

/** Badges for a saved place: its collections newest first, else a plain bookmark. */
export function savedPlaceBadges(
  bookmark: { collectionIds?: string[]; frequentType?: string | null },
  collectionsById: ReadonlyMap<string, Collection>,
): IconBadge[] {
  const badges = (bookmark.collectionIds ?? [])
    .map(id => collectionsById.get(id))
    .filter(c => c !== undefined)
    .map(collectionIcon)
  if (badges.length || bookmark.frequentType) return badges
  return [{ icon: 'Bookmark', iconPack: 'lucide', color: 'cobalt' }]
}
