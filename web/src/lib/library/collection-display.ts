import type { Collection } from '@/types/library.types'
import type { IconBadge } from '@/types/app.types'
import type { ThemeColor } from '@/lib/color/theme-color'
import type { IconPack } from '@/types/icon.types'

export interface CollectionIcon {
  icon?: string
  iconPack: IconPack
  color: ThemeColor
}

/** `ItemIcon` props for a collection; a locked one shows a lock, not its own icon. */
export function collectionIcon(
  collection: Pick<Collection, 'icon' | 'iconPack' | 'iconColor' | 'locked'>,
): CollectionIcon {
  if (collection.locked) {
    return { icon: 'Lock', iconPack: 'lucide', color: 'parchment' }
  }
  return {
    icon: collection.icon ?? undefined,
    iconPack: collection.iconPack ?? 'lucide',
    color: (collection.iconColor as ThemeColor | undefined) ?? 'cobalt',
  }
}

/**
 * Badges for a saved place: its collections newest first, else a plain bookmark.
 * `except` leaves out the collection being viewed, which every row would share.
 */
export function savedPlaceBadges(
  bookmark: { collectionIds?: string[]; frequentType?: string | null },
  collectionsById: ReadonlyMap<string, Collection>,
  except?: string,
): IconBadge[] {
  const collections = (bookmark.collectionIds ?? [])
    .map(id => collectionsById.get(id))
    .filter(c => c !== undefined)
  if (!collections.length && !bookmark.frequentType && !except) {
    return [{ icon: 'Bookmark', iconPack: 'lucide', color: 'cobalt' }]
  }
  return collections.filter(c => c.id !== except).map(collectionIcon)
}
